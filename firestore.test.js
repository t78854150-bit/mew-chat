const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE = "alice_uid_1";
const BOB = "bob_uid_2";
const EVE = "eve_intruder_3";
const PHONE_1 = "+8801708789802";
const PHONE_2 = "+8801703272675";
const EMAIL_1 = "8801708789802@mewchat.app";
const EMAIL_2 = "8801703272675@mewchat.app";
const EMAIL_OTHER = "8801999999999@mewchat.app";
const PHONE_OTHER = "+8801999999999";
const ROOM_ID = "mew_pair_8801703272675_8801708789802";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const ts = () => new Date(Date.now() - 1000);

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

function baseMember(uid, name, phone) {
  const now = ts();
  return {
    userId: uid,
    displayName: name,
    phoneLabel: phone,
    avatarBase64: "",
    online: true,
    typing: false,
    lastSeenMs: Date.now(),
    deliveredMs: 0,
    readMs: 0,
    sendReadReceipts: true,
    autoReplyEnabled: false,
    autoReplyAiEnabled: false,
    autoReplyText: "আমি এখন অনলাইনে নেই, ফিরে এসে উত্তর দেব।",
    publicMemoryCard: "",
    createdAt: now,
    updatedAt: now,
  };
}

function baseMessage(authorUid, senderId, members, text = "Kemon acho?") {
  const now = ts();
  return {
    authorUid,
    senderId,
    memberUids: members,
    type: "TEXT",
    text,
    mediaPayload: "",
    mediaDurationMs: 0,
    replyToId: "",
    reactions: {},
    starredBy: [],
    hiddenFor: [],
    deleted: false,
    edited: false,
    autoReply: authorUid !== senderId,
    clientTimeMs: Date.now(),
    createdAt: now,
    updatedAt: now,
  };
}

test("Unauthenticated and non-allowlisted phone/email users cannot read or write", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const evePhoneDb = testEnv.authenticatedContext(EVE, { phone_number: PHONE_OTHER }).firestore();
  const eveEmailDb = testEnv.authenticatedContext(EVE, { email: EMAIL_OTHER }).firestore();
  const googleOnlyDb = testEnv.authenticatedContext(EVE, { email: "random@gmail.com" }).firestore();

  await assertFails(unauth.collection("users").doc(ALICE).get());
  await assertFails(unauth.collection("rooms").doc(ROOM_ID).get());
  await assertFails(
    evePhoneDb.collection("users").doc(EVE).set({
      userId: EVE,
      displayName: "Eve",
      phoneLabel: PHONE_OTHER,
      activeRoomId: ROOM_ID,
      createdAt: ts(),
      updatedAt: ts(),
    })
  );
  await assertFails(
    eveEmailDb.collection("users").doc(EVE).set({
      userId: EVE,
      displayName: "Eve",
      phoneLabel: PHONE_OTHER,
      activeRoomId: ROOM_ID,
      createdAt: ts(),
      updatedAt: ts(),
    })
  );
  await assertFails(
    googleOnlyDb.collection("rooms").doc(ROOM_ID).set({
      creatorId: EVE,
      memberUids: [EVE],
      pinnedMessageId: "",
      blockedBy: [],
      createdAt: ts(),
      updatedAt: ts(),
    })
  );
});

test("User account & private memory isolation for allowed email-mapped phone", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE, { email: EMAIL_1 }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB, { email: EMAIL_2 }).firestore();
  const now = ts();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).set({
      userId: ALICE,
      displayName: "Alice",
      phoneLabel: PHONE_1,
      activeRoomId: ROOM_ID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE).update({
      isAdmin: true,
      updatedAt: ts(),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("memoryItems").doc("mem1").set({
      category: "like",
      text: "চা খেতে ভালোবাসে",
      createdBy: "AI",
      privateItem: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE).collection("memoryItems").get());
  await assertFails(bobDb.collection("users").doc(ALICE).collection("memoryItems").doc("mem1").get());
});

test("Auto-paired fixed room, pre-join messages, reactions, edits, and auto-reply", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE, { email: EMAIL_1 }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB, { email: EMAIL_2 }).firestore();
  const eveDb = testEnv.authenticatedContext(EVE, { email: EMAIL_OTHER }).firestore();
  const now = ts();

  // Random room IDs are rejected; only the fixed 2-person room is allowed
  await assertFails(
    aliceDb.collection("rooms").doc("RANDOM1").set({
      creatorId: ALICE,
      memberUids: [ALICE],
      pinnedMessageId: "",
      blockedBy: [],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice checks fixed room existence before creating it (matches Kotlin ensureFixedPairRoom flow)
  await assertSucceeds(aliceDb.collection("rooms").doc(ROOM_ID).get());
  await assertFails(aliceDb.collection("rooms").doc("RANDOM1").get());

  // Alice signs up first, creates fixed room, and sends a message before Bob joins
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).set({
      creatorId: ALICE,
      memberUids: [ALICE],
      pinnedMessageId: "",
      blockedBy: [],
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).collection("members").doc(ALICE).set(baseMember(ALICE, "Alice", PHONE_1))
  );
  const earlyMsgRef = aliceDb.collection("rooms").doc(ROOM_ID).collection("messages").doc("msg_early");
  await assertSucceeds(earlyMsgRef.set(baseMessage(ALICE, ALICE, [ALICE], "Waiting for you!")));

  // Bob signs up later and automatically joins the fixed room
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).update({
      memberUids: [ALICE, BOB],
      updatedAt: ts(),
    })
  );
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).collection("members").doc(BOB).set(baseMember(BOB, "Bob", PHONE_2))
  );

  // Bob can list all room messages (including the one Alice sent before Bob signed up)
  await assertSucceeds(bobDb.collection("rooms").doc(ROOM_ID).collection("messages").get());
  await assertFails(eveDb.collection("rooms").doc(ROOM_ID).collection("messages").get());

  // Bob reacts to Alice's message, cannot edit text
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).collection("messages").doc("msg_early").update({
      reactions: { [BOB]: "❤️" },
      updatedAt: ts(),
    })
  );
  await assertFails(
    bobDb.collection("rooms").doc(ROOM_ID).collection("messages").doc("msg_early").update({
      text: "Tampered",
      updatedAt: ts(),
    })
  );

  // Alice edits own message
  await assertSucceeds(
    earlyMsgRef.update({
      text: "Hello best friend!",
      edited: true,
      updatedAt: ts(),
    })
  );

  // Alice writes auto-reply on behalf of offline Bob
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).collection("messages").doc("msg_auto").set(
      baseMessage(ALICE, BOB, [ALICE, BOB], "আমি এখন অনলাইনে নেই, ফিরে এসে উত্তর দেব।")
    )
  );
});
