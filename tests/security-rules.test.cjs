const fs = require("node:fs");
const test = require("node:test");
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds
} = require("@firebase/rules-unit-testing");
const { doc, setDoc, deleteDoc } = require("firebase/firestore");
const { ref, uploadBytes } = require("firebase/storage");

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
  await assertSucceeds(setDoc(purchase, { ...valid, done: true, updatedAt: Date.now() }));
});

test("chat messages require membership and sender identity", async () => {
  const alice = env.authenticatedContext("alice").firestore();
  const outsider = env.authenticatedContext("outsider").firestore();
  const message = {
    text: "Ready",
    imageUrl: null,
    sentAt: Date.now(),
    senderId: "alice"
  };

  await assertFails(setDoc(doc(outsider, `rooms/${roomId}/orders/p1/messages/m1`), message));
  await assertSucceeds(setDoc(doc(alice, `rooms/${roomId}/orders/p1/messages/m1`), message));
});

test("storage accepts room-member images and rejects outsiders and non-images", async () => {
  const aliceStorage = env.authenticatedContext("alice").storage();
  const outsiderStorage = env.authenticatedContext("outsider").storage();
  const image = new Uint8Array([137, 80, 78, 71]);

  await assertSucceeds(uploadBytes(
    ref(aliceStorage, `rooms/${roomId}/chat-images/alice/test.png`),
    image,
    { contentType: "image/png" }
  ));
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
});
