const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_wearwise_1";
const BOB_UID = "bob_wearwise_2";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

function pastDate(msAgo = 2000) {
  return new Date(Date.now() - msAgo);
}

function validWardrobePayload(uid) {
  const ts = pastDate(5000);
  return {
    userId: uid,
    name: "Crisp White Oxford Shirt",
    category: "SHIRTS",
    color: "White",
    style: "Minimal",
    season: "ALL_SEASON",
    occasions: ["OFFICE", "DATE", "CASUAL"],
    description: "Structured cotton button-down shirt.",
    localPhotoPath: `/data/user/0/com.aistudio.wearwise.vzqmbr/files/wardrobe/${uid}/item1.jpg`,
    thumbnailBase64: "dGVzdA==",
    wearCount: 0,
    favorite: false,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validOutfitPayload(uid) {
  const ts = pastDate(5000);
  return {
    userId: uid,
    title: "Monochrome Architectural",
    occasion: "OFFICE",
    source: "TODAY",
    itemIds: ["item_1", "item_2", "item_3"],
    comboSignature: "item_1,item_2,item_3",
    stylingNote: "Pair the white oxford with dark wool trousers and minimalist watch.",
    colorHarmony: "Crisp white balanced by deep charcoal.",
    weatherTip: "Light enough for mild afternoon sun.",
    weatherSummary: "22°C · Clear",
    vibe: "Monochrome Minimal",
    confidenceScore: 94,
    favorite: false,
    worn: false,
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated users cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("wardrobe").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("outfits").get());
  await assertFails(
    db.collection("users").doc(ALICE_UID).collection("wardrobe").doc("item_1").set(validWardrobePayload(ALICE_UID))
  );
});

test("User profile create, partial update, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      city: "New York",
      preferredStyle: "Minimal",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      city: "London",
      updatedAt: pastDate(1000),
    })
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user read/write blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ city: "Paris", updatedAt: pastDate(1000) }));
  // Root user list blocked
  await assertFails(aliceDb.collection("users").get());
});

test("Wardrobe CRUD, empty list, partial updates, and validation guards", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Empty subcollection list must succeed (no existing() dereference)
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("wardrobe").get());

  // Create valid item (no @DocumentId `id` field)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wardrobe").doc("item_1").set(validWardrobePayload(ALICE_UID))
  );

  // Toggle favorite partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wardrobe").doc("item_1").update({
      favorite: true,
      updatedAt: pastDate(1000),
    })
  );

  // Increment wearCount partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wardrobe").doc("item_1").update({
      wearCount: 1,
      updatedAt: pastDate(1000),
    })
  );

  // Edit metadata partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wardrobe").doc("item_1").update({
      name: "Tailored White Oxford",
      category: "SHIRTS",
      updatedAt: pastDate(1000),
    })
  );

  // Reject `@DocumentId` id field on create
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("wardrobe").doc("item_bad_id").set({
      ...validWardrobePayload(ALICE_UID),
      id: "item_bad_id",
    })
  );

  // Reject invalid category
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("wardrobe").doc("item_bad_cat").set({
      ...validWardrobePayload(ALICE_UID),
      category: "HATS",
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("wardrobe").doc("item_future").set({
      ...validWardrobePayload(ALICE_UID),
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("wardrobe").doc("item_1").update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("wardrobe").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("wardrobe").doc("item_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("wardrobe").doc("item_1").delete());

  // Owner delete succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("wardrobe").doc("item_1").delete());
});

test("Outfits CRUD, favorite/worn toggles, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("outfits").get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("outfits").doc("outfit_1").set(validOutfitPayload(ALICE_UID))
  );

  // Favorite + worn toggle
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("outfits").doc("outfit_1").update({
      favorite: true,
      worn: true,
      updatedAt: pastDate(1000),
    })
  );

  // Reject mutating title on outfit after creation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("outfits").doc("outfit_1").update({
      title: "Tampered",
      updatedAt: pastDate(1000),
    })
  );

  // Reject empty itemIds
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("outfits").doc("outfit_empty").set({
      ...validOutfitPayload(ALICE_UID),
      itemIds: [],
    })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("outfits").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("outfits").doc("outfit_1").delete());

  // Owner delete succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("outfits").doc("outfit_1").delete());
});
