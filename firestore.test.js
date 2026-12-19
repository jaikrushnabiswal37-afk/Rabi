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

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const VALID_SHA256 =
  "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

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

test("Unauthenticated user: cannot read or write profiles or hand records", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .set({
        userId: ALICE_UID,
        displayName: "Rogue",
        chipBalance: 5000,
        totalWon: 0,
        handsPlayed: 0,
        handsWon: 0,
        tournamentsWon: 0,
        createdAt: now,
        updatedAt: now,
      })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("hand_records").get()
  );
});

test("Authenticated owner: valid profile create and partial update succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Ace",
      chipBalance: 10000,
      totalWon: 0,
      handsPlayed: 0,
      handsWon: 0,
      tournamentsWon: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      chipBalance: 11250,
      totalWon: 1250,
      handsPlayed: 1,
      handsWon: 1,
      lastBonusDay: "2026-12-16",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt tamper & ghost fields
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation: Alice cannot read or write Bob profile or subcollections", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .set({
        userId: BOB_UID,
        displayName: "Bob",
        chipBalance: 10000,
        totalWon: 0,
        handsPlayed: 0,
        handsWon: 0,
        tournamentsWon: 0,
        createdAt: created,
        updatedAt: created,
      });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .update({ chipBalance: 999999, updatedAt: new Date(Date.now() - 1000) })
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("hand_records").get()
  );
});

test("Hand records & tournaments: immutable audit logs enforce schema and block updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("hand_records")
      .doc("hand_01")
      .set({
        userId: ALICE_UID,
        tableName: "Emerald Hold'em",
        stakeLabel: "50 / 100",
        holeCards: "A♠ K♠",
        communityCards: "Q♠ J♠ 10♠ 4♦ 2♣",
        winningHand: "Royal Flush",
        netDelta: 1850,
        potSize: 3200,
        seedCommitment: VALID_SHA256,
        revealedSeed: "seed_abc12345",
        deckOrder: "As,Ks,Qs,Js,10s,4d,2c",
        outcome: "WIN",
        createdAt: created,
      })
  );

  // List subcollection succeeds for owner
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("hand_records")
      .get()
  );

  // Update must be denied (immutable audit log)
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("hand_records")
      .doc("hand_01")
      .update({ netDelta: 999999 })
  );

  // Tournament creation succeeds, update fails
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("tournaments")
      .doc("tourney_01")
      .set({
        userId: ALICE_UID,
        tableName: "Midnight Sit & Go",
        buyIn: 1000,
        prizeWon: 2800,
        placement: 1,
        playersCount: 4,
        createdAt: created,
      })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("tournaments")
      .doc("tourney_01")
      .update({ prizeWon: 999999 })
  );
});
