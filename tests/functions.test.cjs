"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const { notificationText } = require("../functions/notification-text");

test("collapses whitespace and trims notification text", () => {
  assert.equal(notificationText("  Milk\n\tand   bread  ", "Fallback"), "Milk and bread");
});

test("uses fallback for non-string and empty values", () => {
  assert.equal(notificationText(null, "Fallback"), "Fallback");
  assert.equal(notificationText(" \n\t ", "Fallback"), "Fallback");
});

test("keeps text within the configured maximum length", () => {
  assert.equal(notificationText("12345", "Fallback", 5), "12345");
  assert.equal(notificationText("123456789", "Fallback", 5), "1234…");
});

test("rejects invalid maximum lengths", () => {
  assert.throws(() => notificationText("text", "Fallback", 1), RangeError);
  assert.throws(() => notificationText("text", "Fallback", 2.5), RangeError);
});
