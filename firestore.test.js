const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";
const ALBUM_ID = "album_001";
const ITEM_ID = "item_001";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validAlbumPayload(uid = ALICE_UID) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    entityHeader: "MINISTERIO DE DEFENSA NACIONAL\nPOLICÍA NACIONAL",
    locationDate: "San Luis Tolima, 19 de agosto del 2026",
    actaNumber: "001-2026",
    documentTitle: "ANEXO 1 ACTA No. 001 - GUDES-GUTIC - 2.13",
    warehouseUnit: "Bodega Grupo TIC CENOP",
    responsibleOfficer: "IT. Kevin Arias",
    itemCount: 0,
    status: "BORRADOR",
    createdAt: now,
    updatedAt: now,
  };
}

function validItemPayload(uid = ALICE_UID, albumId = ALBUM_ID) {
  const now = new Date(Date.now() - 1000);
  return {
    userId: uid,
    albumId: albumId,
    orderIndex: 1,
    assetName: "COMPUTADOR",
    serialNumber: "V801267676",
    inventoryPlate: "PN-001",
    brandModel: "Lenovo",
    conditionState: "INSERVIBLE",
    observations: "Equipo obsoleto con falla en placa base",
    inventoryPhotoLocalPath: "/data/user/0/app/files/inv_1.jpg",
    assetPhotoLocalPath: "/data/user/0/app/files/act_1.jpg",
    inventoryPhotoBase64: "AQID",
    assetPhotoBase64: "BAUG",
    createdAt: now,
    updatedAt: now,
  };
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

test("Unauthenticated user cannot read or write albums or items", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("albums").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("albums")
      .doc(ALBUM_ID)
      .set(validAlbumPayload())
  );
});

test("Authenticated owner can create, list, update, and delete albums and items", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const albumRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("albums")
    .doc(ALBUM_ID);

  await assertSucceeds(albumRef.set(validAlbumPayload()));
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("albums").get()
  );

  // Partial metadata update succeeds
  await assertSucceeds(
    albumRef.update({
      actaNumber: "002-2026",
      status: "COMPLETADO",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Item creation succeeds when parent album exists
  const itemRef = albumRef.collection("items").doc(ITEM_ID);
  await assertSucceeds(itemRef.set(validItemPayload()));
  await assertSucceeds(albumRef.collection("items").get());

  // Partial item update succeeds
  await assertSucceeds(
    itemRef.update({
      orderIndex: 1,
      assetName: "COMPUTADOR TODO EN UNO",
      serialNumber: "V801267676",
      inventoryPlate: "PN-001",
      brandModel: "Lenovo ThinkCentre",
      conditionState: "OBSOLETO",
      observations: "Actualizado",
      inventoryPhotoLocalPath: "/data/user/0/app/files/inv_1.jpg",
      assetPhotoLocalPath: "/data/user/0/app/files/act_1.jpg",
      inventoryPhotoBase64: "AQID",
      assetPhotoBase64: "BAUG",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Update itemCount action succeeds
  await assertSucceeds(
    albumRef.update({
      itemCount: 1,
      updatedAt: new Date(Date.now() - 100),
    })
  );

  await assertSucceeds(itemRef.delete());
  await assertSucceeds(albumRef.delete());
});

test("Rejects ghost fields, @DocumentId id field, invalid status, and immutable field mutation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const albumsCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("albums");

  // @DocumentId `id` key rejected
  const withId = validAlbumPayload();
  withId.id = "bad_id";
  await assertFails(albumsCol.doc("album_bad_id").set(withId));

  // Ghost field rejected
  const withGhost = validAlbumPayload();
  withGhost.isAdmin = true;
  await assertFails(albumsCol.doc("album_ghost").set(withGhost));

  // Invalid status enum rejected
  const badStatus = validAlbumPayload();
  badStatus.status = "UNKNOWN";
  await assertFails(albumsCol.doc("album_bad_status").set(badStatus));

  // Future timestamp rejected
  const futureTime = validAlbumPayload();
  futureTime.updatedAt = new Date(Date.now() + 60000);
  await assertFails(albumsCol.doc("album_future").set(futureTime));

  // Orphaned item without parent album rejected
  await assertFails(
    albumsCol
      .doc("non_existent_album")
      .collection("items")
      .doc(ITEM_ID)
      .set(validItemPayload(ALICE_UID, "non_existent_album"))
  );

  // Immutable createdAt mutation rejected
  await assertSucceeds(albumsCol.doc(ALBUM_ID).set(validAlbumPayload()));
  await assertFails(
    albumsCol.doc(ALBUM_ID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Cross-user read and write access is strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("albums")
      .doc(ALBUM_ID)
      .set(validAlbumPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobAlbums = aliceDb
    .collection("users")
    .doc(BOB_UID)
    .collection("albums");

  await assertFails(bobAlbums.get());
  await assertFails(bobAlbums.doc(ALBUM_ID).get());
  await assertFails(
    bobAlbums.doc(ALBUM_ID).update({
      status: "EXPORTADO",
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(bobAlbums.doc(ALBUM_ID).delete());
});
