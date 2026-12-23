const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "owner_uid_1";
const OWNER_EMAIL = "rkelectronicscenter.work@gmail.com";
const FATHER_UID = "father_uid_2";
const FATHER_EMAIL = "father.rkshop@gmail.com";
const STRANGER_UID = "stranger_uid_3";
const STRANGER_EMAIL = "random.user@gmail.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function ownerDb(emailVerified = true) {
  return testEnv
    .authenticatedContext(OWNER_UID, {
      email: OWNER_EMAIL,
      email_verified: emailVerified,
    })
    .firestore();
}

function fatherDb(emailVerified = true) {
  return testEnv
    .authenticatedContext(FATHER_UID, {
      email: FATHER_EMAIL,
      email_verified: emailVerified,
    })
    .firestore();
}

function strangerDb() {
  return testEnv
    .authenticatedContext(STRANGER_UID, {
      email: STRANGER_EMAIL,
      email_verified: true,
    })
    .firestore();
}

async function seedAdminConfig(coAdminEmail = FATHER_EMAIL) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("shop_config")
      .doc("admins")
      .set({
        ownerEmail: OWNER_EMAIL,
        coAdminEmail,
        ownerName: "Owner",
        coAdminName: "Father",
        updatedByUid: OWNER_UID,
        updatedAt: new Date(Date.now() - 5000),
      });
  });
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated & stranger accounts are denied everywhere", async () => {
  await seedAdminConfig(FATHER_EMAIL);
  const unauth = testEnv.unauthenticatedContext().firestore();
  const stranger = strangerDb();

  await assertFails(unauth.collection("shop_config").doc("admins").get());
  await assertFails(unauth.collection("sync_entities").get());
  await assertFails(unauth.collection("sync_events").get());
  await assertFails(unauth.collection("sync_conflicts").get());

  await assertFails(stranger.collection("shop_config").doc("admins").get());
  await assertFails(stranger.collection("sync_entities").get());
  await assertFails(stranger.collection("sync_events").get());
  await assertFails(stranger.collection("sync_conflicts").get());
  await assertFails(
    stranger.collection("sync_events").doc("evt_stranger").set({
      eventType: "STOCK_MOVEMENT",
      eventId: "evt_stranger",
      deviceId: "dev_x",
      adminUid: STRANGER_UID,
      adminEmail: STRANGER_EMAIL,
      recordedAtMs: Date.now() - 1000,
      payload: { quantityDelta: 1 },
      createdAt: new Date(Date.now() - 1000),
    })
  );
});

test("Email spoofing with email_verified=false is strictly rejected", async () => {
  await seedAdminConfig(FATHER_EMAIL);
  const unverifiedOwner = ownerDb(false);
  const unverifiedFather = fatherDb(false);

  await assertFails(unverifiedOwner.collection("shop_config").doc("admins").get());
  await assertFails(unverifiedFather.collection("sync_entities").get());
  await assertFails(unverifiedOwner.collection("sync_events").get());
});

test("Co-admin is denied when unconfigured (empty coAdminEmail) and allowed only after Owner sets it", async () => {
  // Initially unconfigured -> fail closed for father
  await seedAdminConfig("");
  await assertFails(fatherDb().collection("sync_entities").get());

  // Father cannot self-enroll
  await assertFails(
    fatherDb()
      .collection("shop_config")
      .doc("admins")
      .set({
        ownerEmail: OWNER_EMAIL,
        coAdminEmail: FATHER_EMAIL,
        ownerName: "Owner",
        coAdminName: "Father",
        updatedByUid: FATHER_UID,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Owner updates allowlist with father's verified email
  await assertSucceeds(
    ownerDb()
      .collection("shop_config")
      .doc("admins")
      .set({
        ownerEmail: OWNER_EMAIL,
        coAdminEmail: FATHER_EMAIL,
        ownerName: "Shop Owner",
        coAdminName: "Father",
        updatedByUid: OWNER_UID,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Now father can read/sync; father still CANNOT change admin config or delete it
  await assertSucceeds(fatherDb().collection("sync_entities").get());
  await assertFails(
    fatherDb()
      .collection("shop_config")
      .doc("admins")
      .update({
        coAdminEmail: STRANGER_EMAIL,
        updatedByUid: FATHER_UID,
        updatedAt: new Date(Date.now() - 500),
      })
  );
  await assertFails(ownerDb().collection("shop_config").doc("admins").delete());
});

test("sync_entities enforces version, createdAt immutability, no ghost fields, and forbids hard deletes", async () => {
  await seedAdminConfig(FATHER_EMAIL);
  const past = new Date(Date.now() - 10000);
  const now = new Date(Date.now() - 1000);
  const entityKey = "PRODUCT_prod_123";

  // Owner creates v1
  await assertSucceeds(
    ownerDb()
      .collection("sync_entities")
      .doc(entityKey)
      .set({
        recordType: "PRODUCT",
        recordId: "prod_123",
        version: 1,
        baseVersion: 0,
        isDeleted: false,
        deviceId: "phone_owner",
        adminUid: OWNER_UID,
        adminEmail: OWNER_EMAIL,
        clientUpdatedAtMs: Date.now() - 5000,
        payload: { name: "16A MCB", unit: "PCS", sellingPricePaise: 15000 },
        createdAt: past,
        updatedAt: past,
      })
  );

  // Father updates to v2 preserving createdAt and recordId
  await assertSucceeds(
    fatherDb()
      .collection("sync_entities")
      .doc(entityKey)
      .update({
        version: 2,
        baseVersion: 1,
        deviceId: "phone_father",
        adminUid: FATHER_UID,
        adminEmail: FATHER_EMAIL,
        clientUpdatedAtMs: Date.now() - 2000,
        payload: { name: "16A MCB (Havells)", unit: "PCS", sellingPricePaise: 16000 },
        updatedAt: now,
      })
  );

  // Reject version regression
  await assertFails(
    ownerDb()
      .collection("sync_entities")
      .doc(entityKey)
      .update({
        version: 1,
        updatedAt: now,
      })
  );

  // Reject createdAt mutation
  await assertFails(
    ownerDb()
      .collection("sync_entities")
      .doc(entityKey)
      .update({
        version: 3,
        createdAt: now,
        updatedAt: now,
      })
  );

  // Reject ghost field ("Shadow Update")
  await assertFails(
    ownerDb()
      .collection("sync_entities")
      .doc(entityKey)
      .update({
        version: 3,
        ghostField: true,
        updatedAt: now,
      })
  );

  // Reject future timestamp
  await assertFails(
    ownerDb()
      .collection("sync_entities")
      .doc("PRODUCT_prod_future")
      .set({
        recordType: "PRODUCT",
        recordId: "prod_future",
        version: 1,
        baseVersion: 0,
        isDeleted: false,
        deviceId: "phone_owner",
        adminUid: OWNER_UID,
        adminEmail: OWNER_EMAIL,
        clientUpdatedAtMs: Date.now(),
        payload: { name: "Future Item" },
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );

  // Reject hard delete (soft-delete tombstone only)
  await assertFails(ownerDb().collection("sync_entities").doc(entityKey).delete());
});

test("sync_events is strictly append-only immutable (no updates or deletes)", async () => {
  await seedAdminConfig(FATHER_EMAIL);
  const past = new Date(Date.now() - 5000);
  const eventId = "evt_udhaar_001";

  await assertSucceeds(
    fatherDb()
      .collection("sync_events")
      .doc(eventId)
      .set({
        eventType: "UDHAAR_ENTRY",
        eventId,
        deviceId: "phone_father",
        adminUid: FATHER_UID,
        adminEmail: FATHER_EMAIL,
        recordedAtMs: Date.now() - 5000,
        payload: {
          customerId: "cust_1",
          entryType: "DEBIT",
          amountPaise: 50000,
        },
        createdAt: past,
      })
  );

  // Reject duplicate/overwrite update even by Owner
  await assertFails(
    ownerDb()
      .collection("sync_events")
      .doc(eventId)
      .update({
        payload: { customerId: "cust_1", entryType: "DEBIT", amountPaise: 0 },
      })
  );

  // Reject delete even by Owner
  await assertFails(ownerDb().collection("sync_events").doc(eventId).delete());

  // Reject mismatched eventId inside body
  await assertFails(
    ownerDb()
      .collection("sync_events")
      .doc("evt_other")
      .set({
        eventType: "STOCK_MOVEMENT",
        eventId: "evt_mismatch",
        deviceId: "phone_owner",
        adminUid: OWNER_UID,
        adminEmail: OWNER_EMAIL,
        recordedAtMs: Date.now() - 1000,
        payload: { quantityDelta: -2 },
        createdAt: past,
      })
  );
});

test("sync_conflicts preserves both payloads and locks terminal resolved state", async () => {
  await seedAdminConfig(FATHER_EMAIL);
  const past = new Date(Date.now() - 5000);
  const conflictId = "conf_prod_123_1";

  await assertSucceeds(
    ownerDb()
      .collection("sync_conflicts")
      .doc(conflictId)
      .set({
        recordType: "PRODUCT",
        recordId: "prod_123",
        recordLabel: "16A MCB",
        status: "OPEN",
        localDeviceId: "phone_owner",
        remoteDeviceId: "phone_father",
        localPayload: { sellingPricePaise: 15500 },
        remotePayload: { sellingPricePaise: 16000 },
        reportedByUid: OWNER_UID,
        createdAt: past,
        updatedAt: past,
      })
  );

  // Reject tampering with remotePayload during resolution
  await assertFails(
    ownerDb()
      .collection("sync_conflicts")
      .doc(conflictId)
      .update({
        status: "RESOLVED_LOCAL",
        remotePayload: { sellingPricePaise: 0 },
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Valid manual resolution succeeds
  await assertSucceeds(
    ownerDb()
      .collection("sync_conflicts")
      .doc(conflictId)
      .update({
        status: "RESOLVED_LOCAL",
        resolvedByEmail: OWNER_EMAIL,
        resolutionNote: "Verified shelf tag price",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Terminal state locked: cannot mutate again
  await assertFails(
    fatherDb()
      .collection("sync_conflicts")
      .doc(conflictId)
      .update({
        status: "RESOLVED_REMOTE",
        resolutionNote: "Changed my mind",
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Delete forbidden
  await assertFails(ownerDb().collection("sync_conflicts").doc(conflictId).delete());
});

test("shop_config/drive allows both admins to read, restricts edits to owner, and denies strangers", async () => {
  await seedAdminConfig(FATHER_EMAIL);
  const past = new Date(Date.now() - 3000);
  const payload = {
    rootFolderId: "drive_root_abc",
    purchaseBillsFolderId: "drive_pur_1",
    customerBillsFolderId: "drive_cust_1",
    scannedDocsFolderId: "drive_scan_1",
    ownerEmail: OWNER_EMAIL,
    sharedWithEmail: FATHER_EMAIL,
    updatedByUid: OWNER_UID,
    updatedAt: past,
  };

  // Father cannot create/modify shared folder root config
  await assertFails(
    fatherDb().collection("shop_config").doc("drive").set({ ...payload, updatedByUid: FATHER_UID })
  );
  // Stranger cannot access
  await assertFails(strangerDb().collection("shop_config").doc("drive").get());

  // Owner creates config
  await assertSucceeds(ownerDb().collection("shop_config").doc("drive").set(payload));
  // Both Owner and Father can read
  await assertSucceeds(ownerDb().collection("shop_config").doc("drive").get());
  await assertSucceeds(fatherDb().collection("shop_config").doc("drive").get());
  // Delete forbidden
  await assertFails(ownerDb().collection("shop_config").doc("drive").delete());
});

test("drive_attachments enforces verified UPLOADED state, immutability of driveFileId, and two-admin sharing", async () => {
  await seedAdminConfig(FATHER_EMAIL);
  const past = new Date(Date.now() - 3000);
  const attId = "bill_att_001";
  const validDoc = {
    attachmentId: attId,
    sourceType: "CUSTOMER_ATTACHMENT",
    documentCategory: "CUSTOMER_BILL",
    driveFileId: "1AbCdEfGhIjKlMnOpQrStUvWxYz",
    driveFolderId: "drive_cust_1",
    driveWebViewLink: "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrStUvWxYz/view",
    fileName: "Shree_Ram_Udhaar_Bill.pdf",
    mimeType: "application/pdf",
    fileType: "PDF",
    fileSizeBytes: 184320,
    sha256Checksum: "abcdef1234567890",
    customerId: "cust_001",
    transactionId: "udhaar_tx_001",
    transactionType: "UDHAAR_ENTRY",
    status: "UPLOADED",
    uploadedByUid: OWNER_UID,
    uploadedByEmail: OWNER_EMAIL,
    recordedAtMs: Date.now() - 10000,
    uploadedAtMs: Date.now() - 4000,
    createdAt: past,
    updatedAt: past,
  };

  // Reject non-UPLOADED status in verified index
  await assertFails(
    ownerDb()
      .collection("drive_attachments")
      .doc(attId)
      .set({ ...validDoc, status: "PENDING_UPLOAD" })
  );

  // Reject http:// insecure webViewLink
  await assertFails(
    ownerDb()
      .collection("drive_attachments")
      .doc(attId)
      .set({ ...validDoc, driveWebViewLink: "http://evil.example/file" })
  );

  // Owner stores verified attachment metadata
  await assertSucceeds(ownerDb().collection("drive_attachments").doc(attId).set(validDoc));

  // Father can read/list and update linked caption/transaction metadata
  await assertSucceeds(fatherDb().collection("drive_attachments").doc(attId).get());
  await assertSucceeds(fatherDb().collection("drive_attachments").get());
  await assertSucceeds(
    fatherDb()
      .collection("drive_attachments")
      .doc(attId)
      .update({
        caption: "Checked by Father",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Stranger is denied
  await assertFails(strangerDb().collection("drive_attachments").doc(attId).get());

  // Changing driveFileId or uploadedByUid after upload is rejected
  await assertFails(
    fatherDb()
      .collection("drive_attachments")
      .doc(attId)
      .update({
        driveFileId: "tampered_file_id",
        updatedAt: new Date(Date.now() - 500),
      })
  );
  await assertFails(
    fatherDb()
      .collection("drive_attachments")
      .doc(attId)
      .update({
        uploadedByUid: FATHER_UID,
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Delete is rejected
  await assertFails(ownerDb().collection("drive_attachments").doc(attId).delete());
});
