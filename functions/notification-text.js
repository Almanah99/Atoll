"use strict";

function notificationText(value, fallback, maxLength = 180) {
  if (typeof value !== "string") return fallback;
  const normalized = value.replace(/\s+/g, " ").trim();
  if (!normalized) return fallback;
  if (!Number.isInteger(maxLength) || maxLength < 2) {
    throw new RangeError("maxLength must be an integer greater than 1");
  }
  return normalized.length > maxLength
    ? normalized.slice(0, maxLength - 1) + "…"
    : normalized;
}

module.exports = { notificationText };
