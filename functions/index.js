const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");

initializeApp();

exports.notifyOrderChat = onDocumentCreated(
  "rooms/{roomId}/orders/{orderId}/messages/{messageId}",
  async (event) => {
    const data = event.data?.data();
    if (!data) return;
    const db = getFirestore();
    const members = await db.collection("rooms").doc(event.params.roomId)
      .collection("members").get();
    const tokens = [];
    for (const member of members.docs) {
      if (member.id === data.senderId) continue;
      const devices = await member.ref.collection("devices").get();
      for (const device of devices.docs) {
        const token = device.get("token");
        if (token) tokens.push(token);
      }
    }
    if (!tokens.length) return;
    const message = {
      tokens,
      data: {
        title: "Новое сообщение Atoll",
        body: data.text || "Вложено фото",
        roomId: event.params.roomId,
        orderId: event.params.orderId
      },
      android: { priority: "high" }
    };
    const result = await getMessaging().sendEachForMulticast(message);
    const invalid = [];
    result.responses.forEach((response, index) => {
      if (!response.success && [
        "messaging/invalid-registration-token",
        "messaging/registration-token-not-registered"
      ].includes(response.error?.code)) invalid.push(tokens[index]);
    });
    if (invalid.length) {
      const batch = db.batch();
      for (const member of members.docs) {
        const devices = await member.ref.collection("devices").get();
        devices.docs.filter(d => invalid.includes(d.get("token"))).forEach(d => batch.delete(d.ref));
      }
      await batch.commit();
    }
  }
);

exports.notifyPurchaseChange = require("firebase-functions/v2/firestore").onDocumentWritten(
  "rooms/{roomId}/purchases/{purchaseId}",
  async (event) => {
    const after = event.data?.after?.data();
    if (!after) return;
    const db = getFirestore();
    const members = await db.collection("rooms").doc(event.params.roomId).collection("members").get();
    const tokens = [];
    for (const member of members.docs) {
      if (member.id === after.changedBy) continue;
      const devices = await member.ref.collection("devices").get();
      for (const device of devices.docs) {
        const token = device.get("token");
        if (token) tokens.push(token);
      }
    }
    if (!tokens.length) return;
    const action = event.data?.before?.exists ? "Изменён список покупок" : "Новая покупка";
    await getMessaging().sendEachForMulticast({
      tokens,
      data: { title: "Atoll", body: after.title ? action + ": " + after.title : action, roomId: event.params.roomId },
      android: { priority: "high" }
    });
  }
);
