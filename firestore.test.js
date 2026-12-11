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
const KEY_1 = "8801708789802";
const PHONE_2 = "+8801703272675";
const KEY_2 = "8801703272675";
const ROOM_ID = "dm_alice_uid_1_bob_uid_2";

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

function baseUser(uid, name, phone, phoneKey) {
  const now = ts();
  return {
    userId: uid,
    displayName: name,
    phoneNumber: phone,
    phoneKey,
    avatarBase64: "",
    e2eePublicKey: `PUB_${uid}`,
    encryptedPrivateKey: `PKW1:salt:iv:cipher_${uid}`,
    createdAt: now,
    updatedAt: now,
  };
}

function baseDirectory(uid, name, phone, phoneKey) {
  const now = ts();
  return {
    userId: uid,
    phoneKey,
    phoneNumber: phone,
    displayName: name,
    avatarBase64: "",
    e2eePublicKey: `PUB_${uid}`,
    createdAt: now,
    updatedAt: now,
  };
}

function baseRoom(creatorId, members) {
  const now = ts();
  return {
    creatorId,
    memberUids: members,
    pinnedMessageId: "",
    blockedBy: [],
    lastMessageCipher: "",
    lastMessageType: "",
    lastMessageSenderId: "",
    lastMessageTimeMs: 0,
    createdAt: now,
    updatedAt: now,
  };
}

function baseMember(uid, name, phone) {
  const now = ts();
  return {
    userId: uid,
    displayName: name,
    phoneLabel: phone,
    avatarBase64: "",
    e2eePublicKey: `PUB_${uid}`,
    online: true,
    typing: false,
    lastSeenMs: Date.now(),
    deliveredMs: 0,
    readMs: 0,
    sendReadReceipts: true,
    createdAt: now,
    updatedAt: now,
  };
}

function baseEncryptedMessage(senderId, members, cipherText = "E2EE:v1:abc123cipher==") {
  const now = ts();
  return {
    authorUid: senderId,
    senderId,
    memberUids: members,
    type: "TEXT",
    text: cipherText,
    mediaPayload: "",
    mediaDurationMs: 0,
    replyToId: "",
    reactions: {},
    starredBy: [],
    hiddenFor: [],
    deleted: false,
    edited: false,
    clientTimeMs: Date.now(),
    createdAt: now,
    updatedAt: now,
  };
}

test("Unauthenticated users cannot access users, phoneDirectory, or rooms", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE).get());
  await assertFails(unauth.collection("phoneDirectory").doc(KEY_1).get());
  await assertFails(unauth.collection("rooms").doc(ROOM_ID).get());
});

test("Multi-user registration, phoneDirectory exact lookup vs anti-scraping list, and legacy memory removal", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE).set(baseUser(ALICE, "Alice", PHONE_1, KEY_1)));
  await assertSucceeds(aliceDb.collection("phoneDirectory").doc(KEY_1).set(baseDirectory(ALICE, "Alice", PHONE_1, KEY_1)));

  await assertSucceeds(bobDb.collection("users").doc(BOB).set(baseUser(BOB, "Bob", PHONE_2, KEY_2)));
  await assertSucceeds(bobDb.collection("phoneDirectory").doc(KEY_2).set(baseDirectory(BOB, "Bob", PHONE_2, KEY_2)));

  // Bob can look up Alice's exact phoneKey, but CANNOT list/scrape the directory
  await assertSucceeds(bobDb.collection("phoneDirectory").doc(KEY_1).get());
  await assertFails(bobDb.collection("phoneDirectory").get());

  // Bob cannot overwrite Alice's directory entry or user doc
  await assertFails(bobDb.collection("phoneDirectory").doc(KEY_1).update({ displayName: "Hacked", updatedAt: ts() }));
  await assertFails(bobDb.collection("users").doc(ALICE).get());

  // Privilege escalation blocked
  await assertFails(aliceDb.collection("users").doc(ALICE).update({ isAdmin: true, updatedAt: ts() }));

  // Owner can update their FCM token, Bob cannot
  await assertSucceeds(aliceDb.collection("users").doc(ALICE).update({ fcmToken: "fcm_tok_alice_123", updatedAt: ts() }));
  await assertFails(bobDb.collection("users").doc(ALICE).update({ fcmToken: "hijacked", updatedAt: ts() }));

  // Removed memory subcollection is denied
  await assertFails(aliceDb.collection("users").doc(ALICE).collection("memoryItems").doc("m1").set({ text: "x" }));
});

test("1-to-1 E2EE DM room creation, filtered queries, participant isolation, and message edits/reactions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const eveDb = testEnv.authenticatedContext(EVE).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE).set(baseUser(ALICE, "Alice", PHONE_1, KEY_1)));
  await assertSucceeds(bobDb.collection("users").doc(BOB).set(baseUser(BOB, "Bob", PHONE_2, KEY_2)));

  // Cannot create room with non-existent user
  await assertFails(aliceDb.collection("rooms").doc("dm_fake").set(baseRoom(ALICE, [ALICE, "ghost_uid"])));

  // Alice creates DM room with Bob and writes both member profiles (keys)
  await assertSucceeds(aliceDb.collection("rooms").doc(ROOM_ID).set(baseRoom(ALICE, [ALICE, BOB])));
  await assertSucceeds(aliceDb.collection("rooms").doc(ROOM_ID).collection("members").doc(ALICE).set(baseMember(ALICE, "Alice", PHONE_1)));
  await assertSucceeds(aliceDb.collection("rooms").doc(ROOM_ID).collection("members").doc(BOB).set(baseMember(BOB, "Bob", PHONE_2)));

  // Filtered list query for rooms & messages succeeds for members
  await assertSucceeds(aliceDb.collection("rooms").where("memberUids", "array-contains", ALICE).get());
  await assertSucceeds(bobDb.collection("rooms").where("memberUids", "array-contains", BOB).get());

  // Send encrypted message
  const msgRef = aliceDb.collection("rooms").doc(ROOM_ID).collection("messages").doc("msg_1");
  await assertSucceeds(msgRef.set(baseEncryptedMessage(ALICE, [ALICE, BOB])));

  // Update room lastMessageCipher preview
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).update({
      lastMessageCipher: "E2EE:v1:preview==",
      lastMessageType: "TEXT",
      lastMessageSenderId: ALICE,
      lastMessageTimeMs: Date.now(),
      updatedAt: ts(),
    })
  );

  // Filtered messages query succeeds for Bob; Eve is denied (both filtered and unfiltered)
  await assertSucceeds(bobDb.collection("rooms").doc(ROOM_ID).collection("messages").where("memberUids", "array-contains", BOB).get());
  await assertFails(eveDb.collection("rooms").doc(ROOM_ID).collection("messages").get());
  await assertFails(eveDb.collection("rooms").doc(ROOM_ID).collection("messages").where("memberUids", "array-contains", EVE).get());
  await assertFails(eveDb.collection("rooms").doc(ROOM_ID).get());

  // Bob reacts, cannot tamper with Alice's ciphertext, cannot spoof Alice as sender
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).collection("messages").doc("msg_1").update({
      reactions: { [BOB]: "❤️" },
      updatedAt: ts(),
    })
  );
  await assertFails(
    bobDb.collection("rooms").doc(ROOM_ID).collection("messages").doc("msg_1").update({
      text: "Tampered",
      updatedAt: ts(),
    })
  );
  await assertFails(
    bobDb.collection("rooms").doc(ROOM_ID).collection("messages").doc("msg_spoof").set(baseEncryptedMessage(ALICE, [ALICE, BOB]))
  );

  // Alice edits own encrypted message
  await assertSucceeds(
    msgRef.update({
      text: "E2EE:v1:updatedCipher==",
      edited: true,
      updatedAt: ts(),
    })
  );
});

function baseCall(roomId, callerId, calleeId, members, callType = "VIDEO") {
  const now = ts();
  return {
    roomId,
    callerId,
    calleeId,
    memberUids: members,
    callerName: "Alice",
    callerAvatarBase64: "",
    calleeName: "Bob",
    calleeAvatarBase64: "",
    channelName: "mew_call_channel_1",
    callType,
    status: "RINGING",
    ringedAtMs: 0,
    answeredAtMs: 0,
    endedAtMs: 0,
    startedClientMs: Date.now(),
    createdAt: now,
    updatedAt: now,
  };
}

test("Audio/Video call signaling: creation, query alignment, accept/end lifecycle, terminal lock, and security bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const eveDb = testEnv.authenticatedContext(EVE).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE).set(baseUser(ALICE, "Alice", PHONE_1, KEY_1)));
  await assertSucceeds(bobDb.collection("users").doc(BOB).set(baseUser(BOB, "Bob", PHONE_2, KEY_2)));
  await assertSucceeds(aliceDb.collection("rooms").doc(ROOM_ID).set(baseRoom(ALICE, [ALICE, BOB])));

  const callId = "call_101";
  const aliceCallRef = aliceDb.collection("calls").doc(callId);
  const bobCallRef = bobDb.collection("calls").doc(callId);
  const eveCallRef = eveDb.collection("calls").doc(callId);

  // Eve cannot spoof a call as Alice or read/list calls
  await assertFails(eveDb.collection("calls").doc("call_spoof").set(baseCall(ROOM_ID, ALICE, BOB, [ALICE, BOB])));
  await assertFails(eveDb.collection("calls").get());

  // Unfiltered list query fails even for Alice
  await assertFails(aliceDb.collection("calls").get());

  // Alice starts a RINGING call to Bob
  await assertSucceeds(aliceCallRef.set(baseCall(ROOM_ID, ALICE, BOB, [ALICE, BOB], "VIDEO")));

  // Filtered memberUids queries succeed for Alice & Bob; Eve is denied
  await assertSucceeds(aliceDb.collection("calls").where("memberUids", "array-contains", ALICE).get());
  await assertSucceeds(bobDb.collection("calls").where("memberUids", "array-contains", BOB).get());
  await assertFails(eveCallRef.get());

  // Caller cannot fake ringedAtMs or accept their own call; only callee can mark ringing or accept
  await assertFails(aliceCallRef.update({ ringedAtMs: Date.now(), updatedAt: ts() }));
  await assertFails(aliceCallRef.update({ status: "ACCEPTED", answeredAtMs: Date.now(), updatedAt: ts() }));

  // Callee acknowledges ringing first (WhatsApp Calling -> Ringing transition)
  await assertSucceeds(bobCallRef.update({ ringedAtMs: Date.now(), updatedAt: ts() }));

  // Bob accepts the call
  await assertSucceeds(bobCallRef.update({ status: "ACCEPTED", answeredAtMs: Date.now(), updatedAt: ts() }));

  // Ghost field injection fails
  await assertFails(bobCallRef.update({ status: "ENDED", endedAtMs: Date.now(), ghost: true, updatedAt: ts() }));

  // Alice ends the accepted call
  await assertSucceeds(aliceCallRef.update({ status: "ENDED", endedAtMs: Date.now(), updatedAt: ts() }));

  // Terminal state locking: cannot transition out of ENDED
  await assertFails(bobCallRef.update({ status: "ACCEPTED", answeredAtMs: Date.now(), updatedAt: ts() }));

  // Callee can decline a new ringing call
  const declineId = "call_102";
  await assertSucceeds(aliceDb.collection("calls").doc(declineId).set(baseCall(ROOM_ID, ALICE, BOB, [ALICE, BOB], "AUDIO")));
  await assertSucceeds(bobDb.collection("calls").doc(declineId).update({ status: "DECLINED", endedAtMs: Date.now(), updatedAt: ts() }));
});
