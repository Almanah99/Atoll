const fs = require("node:fs");
const test = require("node:test");
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds
} = require("@firebase/rules-unit-testing");
const { doc, setDoc, updateDoc, deleteDoc, getDoc } = require("firebase/firestore");
const { ref, uploadBytes, getBytes, deleteObject } = require("firebase/storage");

let env;
const projectId = "demo-atoll-rules";
const roomId = "room123";

test.before(async () => {
  env = await initializeTestEnvironment({
    projectId,
    firestore: { rules: fs.readFileSync("firestore.rules", "utf8") },
    storage: { rules: fs.readFileSync("storage.rules", "utf8") }
  });
});

test.after(async () => {
  await env.cleanup();
});

test("members can join as themselves but cannot create another member", async () => {
  const alice = env.authenticatedContext("alice").firestore();
  const bobMember = doc(alice, `rooms/${roomId}/members/bob`);
  await assertFails(setDoc(bobMember, { joinedAt: Date.now() }));

  const aliceMember = doc(alice, `rooms/${roomId}/members/alice`);
  await assertSucceeds(setDoc(aliceMember, { joinedAt: Date.now() }));
  await assertFails(setDoc(aliceMember, { joinedAt: Date.now(), role: "admin" }));
  await assertFails(setDoc(aliceMember, { joinedAt: "now" }));
  await assertFails(setDoc(aliceMember, { joinedAt: Date.now() + 1 }));
  await assertFails(deleteDoc(aliceMember));
  await assertFails(setDoc(doc(alice, `rooms/${roomId}/members/alice/devices/device1`), {
    token: "fcm-token",
    updatedAt: Date.now(),
    extra: true
  }));
  await assertSucceeds(setDoc(doc(alice, `rooms/${roomId}/members/alice/devices/device1`), {
    token: "fcm-token",
    updatedAt: Date.now()
  }));
  await assertFails(setDoc(doc(alice, `rooms/${roomId}/members/bob/devices/device1`), {
    token: "spoofed",
    updatedAt: Date.now()
  }));
});

test("only room members can read and write purchases; schema is restricted", async () => {
  const alice = env.authenticatedContext("alice").firestore();
  const outsider = env.authenticatedContext("outsider").firestore();
  const purchase = doc(alice, `rooms/${roomId}/purchases/p1`);
  const valid = {
    title: "Milk",
    done: false,
    updatedAt: Date.now(),
    changedBy: "alice"
  };

  await assertFails(setDoc(doc(outsider, `rooms/${roomId}/purchases/p2`), valid));
  await assertSucceeds(setDoc(purchase, valid));
  await assertFails(setDoc(purchase, { ...valid, admin: true }));
  await assertFails(deleteDoc(purchase));
  await assertSucceeds(updateDoc(purchase, { done: true, updatedAt: Date.now(), changedBy: "alice" }));
  await assertSucceeds(updateDoc(purchase, { title: "Oat milk", updatedAt: Date.now(), changedBy: "alice" }));
  const afterIndependentUpdates = await getDoc(purchase);
  if (afterIndependentUpdates.data().done !== true || afterIndependentUpdates.data().title !== "Oat milk") {
    throw new Error("Field-specific purchase updates overwrote an unrelated field");
  }
  await assertFails(updateDoc(purchase, { done: false, title: "Unexpected", updatedAt: Date.now(), changedBy: "alice" }));
});

test("chat messages enforce sender identity, edit/delete ownership and read receipts", async () => {
  const alice = env.authenticatedContext("alice").firestore();
  const bob = env.authenticatedContext("bob").firestore();
  const outsider = env.authenticatedContext("outsider").firestore();
  const messageRef = doc(alice, `rooms/${roomId}/orders/p1/messages/m1`);
  const message = {
    text: "Ready",
    imageUrl: null,
    sentAt: Date.now(),
    senderId: "alice"
  };

  await assertSucceeds(setDoc(doc(bob, `rooms/${roomId}/members/bob`), { joinedAt: Date.now() }));
  await assertFails(setDoc(doc(outsider, `rooms/${roomId}/orders/p1/messages/m1`), message));
  await assertFails(setDoc(doc(alice, `rooms/${roomId}/orders/p1/messages/spoof`), { ...message, senderId: "bob" }));
  await assertFails(setDoc(doc(alice, `rooms/${roomId}/orders/p1/messages/extra`), { ...message, readBy: ["alice"] }));
  await assertSucceeds(setDoc(messageRef, message));

  await assertSucceeds(updateDoc(messageRef, { text: "Ready now", editedAt: Date.now() }));
  await assertFails(updateDoc(messageRef, { text: "Bad timestamp", editedAt: "later" }));
  await assertFails(updateDoc(messageRef, { senderId: "bob", text: "Spoofed sender", editedAt: Date.now() }));
  await assertFails(updateDoc(messageRef, { imageUrl: "https://example.com/forged.jpg" }));
  await assertFails(updateDoc(doc(bob, `rooms/${roomId}/orders/p1/messages/m1`), { text: "Changed by Bob" }));

  await assertSucceeds(updateDoc(doc(bob, `rooms/${roomId}/orders/p1/messages/m1`), { readBy: ["bob"] }));
  await assertFails(updateDoc(doc(bob, `rooms/${roomId}/orders/p1/messages/m1`), { readBy: ["bob", "alice"] }));

  await assertFails(deleteDoc(doc(bob, `rooms/${roomId}/orders/p1/messages/m1`)));
  await assertSucceeds(deleteDoc(messageRef));
});

test("storage accepts room-member images and rejects outsiders and non-images", async () => {
  const aliceStorage = env.authenticatedContext("alice").storage();
  const outsiderStorage = env.authenticatedContext("outsider").storage();
  const image = new Uint8Array([137, 80, 78, 71]);
  await env.withSecurityRulesDisabled(async context => {
    await setDoc(doc(context.firestore(), `rooms/${roomId}/members/alice`), { joinedAt: Date.now() });
  });

  await assertSucceeds(uploadBytes(
    ref(aliceStorage, `rooms/${roomId}/chat-images/alice/test.png`),
    image,
    { contentType: "image/png" }
  ));
  await assertSucceeds(getBytes(ref(aliceStorage, `rooms/${roomId}/chat-images/alice/test.png`)));
  await assertFails(getBytes(ref(outsiderStorage, `rooms/${roomId}/chat-images/alice/test.png`)));
  await assertFails(uploadBytes(
    ref(outsiderStorage, `rooms/${roomId}/chat-images/outsider/test.png`),
    image,
    { contentType: "image/png" }
  ));
  await assertFails(uploadBytes(
    ref(aliceStorage, `rooms/${roomId}/chat-images/alice/test.txt`),
    image,
    { contentType: "text/plain" }
  ));
  await assertFails(uploadBytes(
    ref(aliceStorage, `rooms/${roomId}/chat-images/alice/vector.svg`),
    image,
    { contentType: "image/svg+xml" }
  ));
  await assertFails(uploadBytes(
    ref(aliceStorage, `rooms/${roomId}/chat-images/alice/oversized.jpg`),
    new Uint8Array(10 * 1024 * 1024 + 1),
    { contentType: "image/jpeg" }
  ));
  await assertFails(uploadBytes(
    ref(aliceStorage, `rooms/${roomId}/chat-images/bob/foreign.png`),
    image,
    { contentType: "image/png" }
  ));
  await env.withSecurityRulesDisabled(async context => {
    await setDoc(doc(context.firestore(), `rooms/${roomId}/members/bob`), { joinedAt: Date.now() });
  });
  const bobStorage = env.authenticatedContext("bob").storage();
  await assertSucceeds(uploadBytes(
    ref(bobStorage, `rooms/${roomId}/chat-images/bob/private.png`),
    image,
    { contentType: "image/png" }
  ));
  await assertFails(deleteObject(ref(aliceStorage, `rooms/${roomId}/chat-images/bob/private.png`)));
  await assertSucceeds(deleteObject(ref(bobStorage, `rooms/${roomId}/chat-images/bob/private.png`)));
  await assertSucceeds(deleteObject(ref(aliceStorage, `rooms/${roomId}/chat-images/alice/test.png`)));
});
