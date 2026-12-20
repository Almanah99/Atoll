const { onDocumentCreated, onDocumentWritten } = require("firebase-functions/v2/firestore");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");

initializeApp();

const { notificationText } = require("./notification-text");

async function sendRoomNotification(roomId, excludeUid, data) {
  const db = getFirestore();
  const members = await db.collection("rooms").doc(roomId).collection("members").get();
  const tokenRefs = new Map();

  const eligibleMembers = members.docs.filter(member => member.id !== excludeUid);
  const deviceSnapshots = await Promise.all(
    eligibleMembers.map(member => member.ref.collection("devices").get())
  );

  for (const devices of deviceSnapshots) {
    for (const device of devices.docs) {
      const token = device.get("token");
      if (typeof token !== "string" || token.length === 0) continue;
      if (!tokenRefs.has(token)) tokenRefs.set(token, []);
      tokenRefs.get(token).push(device.ref);
    }
  }

  const tokens = [...tokenRefs.keys()];
  if (!tokens.length) return;

  const invalidRefs = [];
  for (let start = 0; start < tokens.length; start += 500) {
    const chunk = tokens.slice(start, start + 500);
    const result = await getMessaging().sendEachForMulticast({
      tokens: chunk,
      data,
      android: { priority: "high" }
    });

    const failureCounts = {};
    result.responses.forEach((response, index) => {
      if (response.success) return;
      const code = response.error?.code || "messaging/unknown-error";
      failureCounts[code] = (failureCounts[code] || 0) + 1;
      if ([
        "messaging/invalid-registration-token",
        "messaging/registration-token-not-registered"
      ].includes(code)) {
        invalidRefs.push(...(tokenRefs.get(chunk[index]) || []));
      }
    });
    if (Object.keys(failureCounts).length) {
      // Never log registration tokens or message contents.
      console.error("Atoll FCM chunk delivery failures", {
        roomId,
        failed: result.failureCount,
        total: chunk.length,
        errors: failureCounts
      });
    }
  }

  for (let start = 0; start < invalidRefs.length; start += 450) {
    const batch = db.batch();
    invalidRefs.slice(start, start + 450).forEach(ref => batch.delete(ref));
    await batch.commit();
  }
}

exports.notifyOrderChat = onDocumentCreated(
  "rooms/{roomId}/orders/{orderId}/messages/{messageId}",
  async (event) => {
    const message = event.data?.data();
    if (!message) return;

    await sendRoomNotification(event.params.roomId, message.senderId, {
      eventId: event.id,
      type: "chat_message",
      title: "Новое сообщение Atoll",
      body: notificationText(message.text, "Вложено фото"),
      roomId: event.params.roomId,
      orderId: event.params.orderId
    });
  }
);

exports.notifyPurchaseChange = onDocumentWritten(
  "rooms/{roomId}/purchases/{purchaseId}",
  async (event) => {
    const before = event.data?.before?.data();
    const after = event.data?.after?.data();
    if (!before && !after) return;

    const deleted = !after || after.deleted === true;
    if (deleted && before?.deleted === true) return;
    const purchase = after || before;
    const actorUid = after?.changedBy || before?.changedBy;
    const action = deleted
      ? "Покупка удалена"
      : before
        ? "Изменён список покупок"
        : "Новая покупка";

    await sendRoomNotification(event.params.roomId, actorUid, {
      eventId: event.id,
      type: deleted ? "purchase_deleted" : "purchase_changed",
      title: "Atoll",
      body: action + (purchase.title
        ? ": " + notificationText(purchase.title, "Покупка", 120)
        : ""),
      roomId: event.params.roomId,
      purchaseId: event.params.purchaseId
    });
  }
);
