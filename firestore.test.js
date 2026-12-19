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

  // Owner can update their FCM token and 3D avatar config, Bob cannot
  await assertSucceeds(aliceDb.collection("users").doc(ALICE).update({ fcmToken: "fcm_tok_alice_123", updatedAt: ts() }));
  await assertFails(bobDb.collection("users").doc(ALICE).update({ fcmToken: "hijacked", updatedAt: ts() }));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE).update({ avatarConfigJson: "{\"st\":2,\"hr\":3}", updatedAt: ts() }));
  await assertFails(aliceDb.collection("users").doc(ALICE).update({ avatarConfigJson: "x".repeat(2050), updatedAt: ts() }));
  await assertFails(bobDb.collection("users").doc(ALICE).update({ avatarConfigJson: "{\"st\":0}", updatedAt: ts() }));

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

const CAROL = "carol_uid_3";
const DAVE = "dave_uid_4";
const GROUP_ID = "grp_team_mew_1";
const INVITE_CODE = "MEW-TEAM99AABB";

function baseGroupRoom(creatorId, members, admins = [creatorId], overrides = {}) {
  const now = ts();
  return {
    creatorId,
    roomType: "GROUP",
    groupName: "Mew Builders",
    groupDescription: "End-to-end encrypted group",
    groupAvatarBase64: "",
    memberUids: members,
    adminUids: admins,
    onlyAdminsCanMessage: false,
    onlyAdminsCanEditInfo: true,
    onlyAdminsCanAddMembers: true,
    inviteCode: "",
    inviteEnabled: false,
    pinnedMessageId: "",
    blockedBy: [],
    lastMessageCipher: "",
    lastMessageType: "",
    lastMessageSenderId: "",
    lastMessageTimeMs: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function baseGroupMember(uid, name, phone, role = "MEMBER") {
  return {
    ...baseMember(uid, name, phone),
    role,
    encryptedGroupKey: `GK1:senderPub:wrapped_${uid}`,
  };
}

function basePollMessage(senderId, members) {
  return {
    ...baseEncryptedMessage(senderId, members, "E2EE:v1:pollJson=="),
    type: "POLL",
    pollVotes: {},
    pollClosed: false,
  };
}

function baseGroupCall(roomId, callerId, members, groupName = "Mew Builders", callType = "VIDEO") {
  const now = ts();
  return {
    roomId,
    callerId,
    calleeId: "GROUP",
    callScope: "GROUP",
    groupName,
    memberUids: members,
    activeParticipantUids: [callerId],
    callerName: "Alice",
    callerAvatarBase64: "",
    calleeName: groupName,
    calleeAvatarBase64: "",
    channelName: "mew_grp_call_1",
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

test("Group creation, admin permissions, membership management, and removed member isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL).firestore();
  const eveDb = testEnv.authenticatedContext(EVE).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE).set(baseUser(ALICE, "Alice", PHONE_1, KEY_1)));
  await assertSucceeds(bobDb.collection("users").doc(BOB).set(baseUser(BOB, "Bob", PHONE_2, KEY_2)));
  await assertSucceeds(carolDb.collection("users").doc(CAROL).set(baseUser(CAROL, "Carol", "+8801811111111", "8801811111111")));

  // Creator must include self in adminUids; non-member Eve cannot create group
  await assertFails(aliceDb.collection("rooms").doc("grp_bad").set(baseGroupRoom(ALICE, [ALICE, BOB], [BOB])));
  await assertFails(eveDb.collection("rooms").doc("grp_spoof").set(baseGroupRoom(ALICE, [ALICE, BOB], [ALICE])));

  // Alice creates GROUP room with Bob
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).set(baseGroupRoom(ALICE, [ALICE, BOB], [ALICE])));
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).collection("members").doc(ALICE).set(baseGroupMember(ALICE, "Alice", PHONE_1, "ADMIN")));
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).collection("members").doc(BOB).set(baseGroupMember(BOB, "Bob", PHONE_2, "MEMBER")));

  // Members can list members subcollection; Eve cannot
  await assertSucceeds(bobDb.collection("rooms").doc(GROUP_ID).collection("members").get());
  await assertFails(eveDb.collection("rooms").doc(GROUP_ID).collection("members").get());

  // onlyAdminsCanEditInfo = true -> Bob denied editing group info; Alice allowed
  await assertFails(bobDb.collection("rooms").doc(GROUP_ID).update({ groupName: "Bob's Group", updatedAt: ts() }));
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).update({ groupName: "Mew Core", updatedAt: ts() }));

  // Bob cannot escalate self to admin or change onlyAdminsCanMessage
  await assertFails(bobDb.collection("rooms").doc(GROUP_ID).update({ adminUids: [ALICE, BOB], updatedAt: ts() }));
  await assertFails(bobDb.collection("rooms").doc(GROUP_ID).update({ onlyAdminsCanMessage: true, updatedAt: ts() }));

  // Admin locks chat (onlyAdminsCanMessage = true) -> Bob blocked from sending TEXT messages
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).update({ onlyAdminsCanMessage: true, updatedAt: ts() }));
  await assertFails(bobDb.collection("rooms").doc(GROUP_ID).collection("messages").doc("m_blocked").set(baseEncryptedMessage(BOB, [ALICE, BOB])));
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).collection("messages").doc("m_admin").set(baseEncryptedMessage(ALICE, [ALICE, BOB])));

  // Unlock messaging & allow all members to add others
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).update({
    onlyAdminsCanMessage: false,
    onlyAdminsCanAddMembers: false,
    updatedAt: ts(),
  }));

  // Bob adds Carol (allowed when onlyAdminsCanAddMembers == false), then creates Carol's member doc
  await assertSucceeds(bobDb.collection("rooms").doc(GROUP_ID).update({
    memberUids: [ALICE, BOB, CAROL],
    updatedAt: ts(),
  }));
  await assertSucceeds(bobDb.collection("rooms").doc(GROUP_ID).collection("members").doc(CAROL).set(baseGroupMember(CAROL, "Carol", "+8801811111111", "MEMBER")));

  // Non-admin Bob CANNOT remove Carol
  await assertFails(bobDb.collection("rooms").doc(GROUP_ID).update({ memberUids: [ALICE, BOB], updatedAt: ts() }));

  // Admin Alice promotes Bob to Admin, then removes Carol
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).update({ adminUids: [ALICE, BOB], updatedAt: ts() }));
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).collection("members").doc(BOB).update({ role: "ADMIN", updatedAt: ts() }));

  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).update({
    memberUids: [ALICE, BOB],
    adminUids: [ALICE, BOB],
    updatedAt: ts(),
  }));
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).collection("members").doc(CAROL).delete());

  // Removed member Carol loses access to group room and messages immediately
  await assertFails(carolDb.collection("rooms").doc(GROUP_ID).get());
  await assertFails(carolDb.collection("rooms").doc(GROUP_ID).collection("messages").where("memberUids", "array-contains", CAROL).get());

  // Bob leaves cleanly (demotes self to non-admin if removing self from memberUids)
  await assertSucceeds(bobDb.collection("rooms").doc(GROUP_ID).update({
    memberUids: [ALICE],
    adminUids: [ALICE],
    updatedAt: ts(),
  }));
});

test("Group polls, single-user vote isolation, admin moderation, and invite-link join", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE).set(baseUser(ALICE, "Alice", PHONE_1, KEY_1)));
  await assertSucceeds(bobDb.collection("users").doc(BOB).set(baseUser(BOB, "Bob", PHONE_2, KEY_2)));
  await assertSucceeds(daveDb.collection("users").doc(DAVE).set(baseUser(DAVE, "Dave", "+8801911111111", "8801911111111")));

  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).set(baseGroupRoom(ALICE, [ALICE, BOB], [ALICE])));

  // Bob creates a group POLL
  const pollRef = bobDb.collection("rooms").doc(GROUP_ID).collection("messages").doc("poll_1");
  await assertSucceeds(pollRef.set(basePollMessage(BOB, [ALICE, BOB])));

  // Alice votes; Bob votes; Bob CANNOT tamper with Alice's vote
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).collection("messages").doc("poll_1").update({
    pollVotes: { [ALICE]: "0" },
    updatedAt: ts(),
  }));
  await assertSucceeds(pollRef.update({
    pollVotes: { [ALICE]: "0", [BOB]: "1" },
    updatedAt: ts(),
  }));
  await assertFails(pollRef.update({
    pollVotes: { [ALICE]: "1", [BOB]: "1" },
    updatedAt: ts(),
  }));

  // Group Admin Alice closes Bob's poll; subsequent votes are rejected
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).collection("messages").doc("poll_1").update({
    pollClosed: true,
    updatedAt: ts(),
  }));
  await assertFails(pollRef.update({
    pollVotes: { [ALICE]: "0", [BOB]: "0" },
    updatedAt: ts(),
  }));

  // Group Admin Alice deletes Bob's normal message for everyone
  const bobMsgRef = bobDb.collection("rooms").doc(GROUP_ID).collection("messages").doc("bob_msg");
  await assertSucceeds(bobMsgRef.set(baseEncryptedMessage(BOB, [ALICE, BOB])));
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).collection("messages").doc("bob_msg").update({
    deleted: true,
    text: "",
    mediaPayload: "",
    reactions: {},
    updatedAt: ts(),
  }));

  // Admin creates invite doc & enables invite on room
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).update({
    inviteCode: INVITE_CODE,
    inviteEnabled: true,
    updatedAt: ts(),
  }));
  await assertSucceeds(aliceDb.collection("groupInvites").doc(INVITE_CODE).set({
    inviteCode: INVITE_CODE,
    roomId: GROUP_ID,
    creatorId: ALICE,
    groupName: "Mew Builders",
    groupDescription: "End-to-end encrypted group",
    groupAvatarBase64: "",
    memberCount: 2,
    inviteWrappedKey: "IK1:ivAndWrappedGroupKey==",
    enabled: true,
    createdAt: ts(),
    updatedAt: ts(),
  }));

  // Dave can look up exact inviteCode, CANNOT list all groupInvites
  await assertSucceeds(daveDb.collection("groupInvites").doc(INVITE_CODE).get());
  await assertFails(daveDb.collection("groupInvites").get());

  // Dave cannot escalate self to admin while joining via invite
  await assertFails(daveDb.collection("rooms").doc(GROUP_ID).update({
    memberUids: [ALICE, BOB, DAVE],
    adminUids: [ALICE, DAVE],
    updatedAt: ts(),
  }));

  // Dave self-joins group via valid invite link, writes own member doc & increments memberCount
  await assertSucceeds(daveDb.collection("rooms").doc(GROUP_ID).update({
    memberUids: [ALICE, BOB, DAVE],
    updatedAt: ts(),
  }));
  await assertSucceeds(daveDb.collection("rooms").doc(GROUP_ID).collection("members").doc(DAVE).set(baseGroupMember(DAVE, "Dave", "+8801911111111", "MEMBER")));
  await assertSucceeds(daveDb.collection("groupInvites").doc(INVITE_CODE).update({
    memberCount: 3,
    updatedAt: ts(),
  }));
});

test("Multi-party group call signaling: ringing, late joiners, leave without terminating active call, and final end", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL).firestore();
  const eveDb = testEnv.authenticatedContext(EVE).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE).set(baseUser(ALICE, "Alice", PHONE_1, KEY_1)));
  await assertSucceeds(bobDb.collection("users").doc(BOB).set(baseUser(BOB, "Bob", PHONE_2, KEY_2)));
  await assertSucceeds(carolDb.collection("users").doc(CAROL).set(baseUser(CAROL, "Carol", "+8801811111111", "8801811111111")));
  await assertSucceeds(aliceDb.collection("rooms").doc(GROUP_ID).set(baseGroupRoom(ALICE, [ALICE, BOB, CAROL], [ALICE])));

  const gCallId = "gcall_901";
  const aRef = aliceDb.collection("calls").doc(gCallId);
  const bRef = bobDb.collection("calls").doc(gCallId);
  const cRef = carolDb.collection("calls").doc(gCallId);

  await assertSucceeds(aRef.set(baseGroupCall(GROUP_ID, ALICE, [ALICE, BOB, CAROL])));
  await assertFails(eveDb.collection("calls").doc(gCallId).get());

  // Bob acknowledges ringing; Bob joins call
  await assertSucceeds(bRef.update({ ringedAtMs: Date.now(), updatedAt: ts() }));
  await assertSucceeds(bRef.update({
    status: "ACCEPTED",
    answeredAtMs: Date.now(),
    activeParticipantUids: [ALICE, BOB],
    updatedAt: ts(),
  }));

  // Carol late-joins while call is already ACCEPTED
  await assertSucceeds(cRef.update({
    status: "ACCEPTED",
    answeredAtMs: Date.now(),
    activeParticipantUids: [ALICE, BOB, CAROL],
    updatedAt: ts(),
  }));

  // Bob leaves; call stays ACCEPTED because Alice & Carol remain active
  await assertSucceeds(bRef.update({
    status: "ACCEPTED",
    endedAtMs: Date.now(),
    activeParticipantUids: [ALICE, CAROL],
    updatedAt: ts(),
  }));

  // Alice & Carol leave; final participant transitions status to ENDED
  await assertSucceeds(aRef.update({
    status: "ACCEPTED",
    endedAtMs: Date.now(),
    activeParticipantUids: [CAROL],
    updatedAt: ts(),
  }));
  await assertSucceeds(cRef.update({
    status: "ENDED",
    endedAtMs: Date.now(),
    activeParticipantUids: [],
    updatedAt: ts(),
  }));
});

test("Strike Zone 3D /fpsRooms allows 1v1-4v4 creation, join, host team swap, and host-only delete", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const eveDb = testEnv.authenticatedContext(EVE).firestore();
  const roomId = "ZX94KP";

  const roomPayload = {
    roomId,
    hostUid: ALICE,
    teamSize: 2,
    status: "WAITING",
    alphaScore: 0,
    bravoScore: 0,
    targetKills: 14,
    memberUids: [ALICE],
    teamMap: { [ALICE]: "ALPHA" },
    nameMap: { [ALICE]: "Alice" },
    avatarMap: { [ALICE]: "" },
    players: { [ALICE]: "Alice,ALPHA,-38.00,0.00,36.00,45.0,0.0,100,1,0,0,0,0,0" },
    lastKillEvent: "",
    winnerTeam: "",
    createdAt: ts(),
    updatedAt: ts(),
  };

  // Unauthenticated cannot read or create
  await assertFails(unauthDb.collection("fpsRooms").doc(roomId).get());
  await assertFails(unauthDb.collection("fpsRooms").doc(roomId).set(roomPayload));

  // Alice creates valid 2v2 room
  await assertSucceeds(aliceDb.collection("fpsRooms").doc(roomId).set(roomPayload));

  // Bob joins WAITING room
  await assertSucceeds(bobDb.collection("fpsRooms").doc(roomId).update({
    memberUids: [ALICE, BOB],
    [`teamMap.${BOB}`]: "BRAVO",
    [`nameMap.${BOB}`]: "Bob",
    [`avatarMap.${BOB}`]: "",
    [`players.${BOB}`]: "Bob,BRAVO,38.00,0.00,-36.00,225.0,0.0,100,1,0,0,0,0,0",
    updatedAt: ts(),
  }));

  // Host Alice swaps Bob to ALPHA team
  await assertSucceeds(aliceDb.collection("fpsRooms").doc(roomId).update({
    [`teamMap.${BOB}`]: "ALPHA",
    [`players.${BOB}`]: "Bob,ALPHA,-34.00,0.00,39.00,40.0,0.0,100,1,0,0,0,0,0",
    updatedAt: ts(),
  }));

  // Host starts match
  await assertSucceeds(aliceDb.collection("fpsRooms").doc(roomId).update({
    status: "PLAYING",
    updatedAt: ts(),
  }));

  // Intruder Eve cannot join or delete once PLAYING
  await assertFails(eveDb.collection("fpsRooms").doc(roomId).update({
    memberUids: [ALICE, BOB, EVE],
    updatedAt: ts(),
  }));
  await assertFails(bobDb.collection("fpsRooms").doc(roomId).delete());
  await assertSucceeds(aliceDb.collection("fpsRooms").doc(roomId).delete());
});

test("Strike Zone 3D /fpsRooms validates mapId, mapVotes, CTF targetKills, and ctfState sync", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const eveDb = testEnv.authenticatedContext(EVE).firestore();
  const roomId = "CTF301";

  const ctfPayload = {
    roomId,
    hostUid: ALICE,
    teamSize: 2,
    gameMode: "CTF",
    mapId: "RIDGE_OUTPOST",
    mapVotes: { [ALICE]: "RIDGE_OUTPOST" },
    ctfState: "HOME,0.00,-34.00,|HOME,0.00,34.00,",
    status: "WAITING",
    alphaScore: 0,
    bravoScore: 0,
    targetKills: 3,
    memberUids: [ALICE],
    teamMap: { [ALICE]: "ALPHA" },
    nameMap: { [ALICE]: "Alice" },
    avatarMap: { [ALICE]: "" },
    players: { [ALICE]: "Alice,ALPHA,-38.00,0.00,36.00,45.0,0.0,100,1,0,0,0,0,0" },
    lastKillEvent: "",
    winnerTeam: "",
    createdAt: ts(),
    updatedAt: ts(),
  };

  // Bogus mapId rejected
  await assertFails(aliceDb.collection("fpsRooms").doc("BADMAP").set({ ...ctfPayload, roomId: "BADMAP", mapId: "FAKE_MAP" }));

  // Valid CTF room with targetKills=3 and RIDGE_OUTPOST succeeds
  await assertSucceeds(aliceDb.collection("fpsRooms").doc(roomId).set(ctfPayload));

  // Bob joins and votes for WAREHOUSE
  await assertSucceeds(bobDb.collection("fpsRooms").doc(roomId).update({
    memberUids: [ALICE, BOB],
    [`teamMap.${BOB}`]: "BRAVO",
    [`nameMap.${BOB}`]: "Bob",
    [`avatarMap.${BOB}`]: "",
    [`players.${BOB}`]: "Bob,BRAVO,38.00,0.00,-36.00,225.0,0.0,100,1,0,0,0,0,0",
    updatedAt: ts(),
  }));
  await assertSucceeds(bobDb.collection("fpsRooms").doc(roomId).update({
    [`mapVotes.${BOB}`]: "WAREHOUSE",
    updatedAt: ts(),
  }));

  // Host locks winning map & updates CTF flag sync state during match
  await assertSucceeds(aliceDb.collection("fpsRooms").doc(roomId).update({
    mapId: "WAREHOUSE",
    status: "PLAYING",
    ctfState: `CARRIED,2.50,-4.25,${BOB}|HOME,0.00,18.00,`,
    updatedAt: ts(),
  }));

  // Intruder Eve cannot modify map votes or CTF state
  await assertFails(eveDb.collection("fpsRooms").doc(roomId).update({
    [`mapVotes.${EVE}`]: "SANDSTONE",
    updatedAt: ts(),
  }));
  await assertFails(eveDb.collection("fpsRooms").doc(roomId).update({
    ctfState: "HOME,0,0,|HOME,0,0,",
    updatedAt: ts(),
  }));
});

test("Strike Zone 3D /fpsStats allows owner-only writes, blocks tampering, and allows signed-in leaderboard reads", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();

  const aliceStats = {
    userId: ALICE,
    displayName: "Alice",
    avatarBase64: "",
    xp: 640,
    level: 2,
    kills: 8,
    deaths: 3,
    headshots: 4,
    shotsHit: 22,
    matchesPlayed: 2,
    matchesWon: 1,
    bestStreak: 4,
    updatedAt: ts(),
  };

  // Unauthenticated cannot read or write stats
  await assertFails(unauthDb.collection("fpsStats").doc(ALICE).get());
  await assertFails(unauthDb.collection("fpsStats").doc(ALICE).set(aliceStats));

  // Alice can write her own valid stats
  await assertSucceeds(aliceDb.collection("fpsStats").doc(ALICE).set(aliceStats));

  // Bob can read leaderboard & Alice's stats, but CANNOT modify or delete Alice's stats
  await assertSucceeds(bobDb.collection("fpsStats").orderBy("xp", "desc").get());
  await assertSucceeds(bobDb.collection("fpsStats").doc(ALICE).get());
  await assertFails(bobDb.collection("fpsStats").doc(ALICE).update({ xp: 99999, updatedAt: ts() }));
  await assertFails(bobDb.collection("fpsStats").doc(ALICE).delete());

  // Invalid bounds (headshots > kills or injected field) are rejected
  await assertFails(aliceDb.collection("fpsStats").doc(ALICE).update({ headshots: 99, updatedAt: ts() }));
  await assertFails(aliceDb.collection("fpsStats").doc(ALICE).update({ isAdmin: true, updatedAt: ts() }));
});

test("Strike Zone 3D /fpsMissions enforces strictly private owner-only read/write, no listing, and valid schema", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();

  const aliceMissions = {
    userId: ALICE,
    dateKey: "2026-12-19",
    matchesPlayed: 2,
    kills: 16,
    headshots: 10,
    wins: 1,
    claimedIds: ["play_2"],
    updatedAt: ts(),
  };

  // Unauthenticated denied
  await assertFails(unauthDb.collection("fpsMissions").doc(ALICE).get());
  await assertFails(unauthDb.collection("fpsMissions").doc(ALICE).set(aliceMissions));

  // Owner Alice can create, read, and update her own valid daily missions doc
  await assertSucceeds(aliceDb.collection("fpsMissions").doc(ALICE).set(aliceMissions));
  await assertSucceeds(aliceDb.collection("fpsMissions").doc(ALICE).get());
  await assertSucceeds(aliceDb.collection("fpsMissions").doc(ALICE).update({
    claimedIds: ["play_2", "kills_15"],
    updatedAt: ts(),
  }));

  // Bob cannot read, write, or delete Alice's missions, and nobody can list /fpsMissions
  await assertFails(bobDb.collection("fpsMissions").doc(ALICE).get());
  await assertFails(bobDb.collection("fpsMissions").doc(ALICE).update({ wins: 3, updatedAt: ts() }));
  await assertFails(bobDb.collection("fpsMissions").doc(ALICE).delete());
  await assertFails(aliceDb.collection("fpsMissions").get());
  await assertFails(bobDb.collection("fpsMissions").get());

  // Malformed dateKey or injected extra field is rejected
  await assertFails(aliceDb.collection("fpsMissions").doc(ALICE).update({ dateKey: "12-19-2026", updatedAt: ts() }));
  await assertFails(aliceDb.collection("fpsMissions").doc(ALICE).update({ cheatXp: 9999, updatedAt: ts() }));
});
