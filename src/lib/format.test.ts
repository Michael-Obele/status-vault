import { describe, expect, it } from "vitest";
import { formatBytes, formatCount, formatExpiry } from "./format";

describe("formatBytes", () => {
  it("handles zero and small values", () => {
    expect(formatBytes(0)).toBe("0 B");
    expect(formatBytes(512)).toBe("512 B");
  });
  it("uses binary units with human digits", () => {
    expect(formatBytes(1024)).toBe("1 KB");
    expect(formatBytes(4.2 * 1024 * 1024)).toBe("4.2 MB");
    expect(formatBytes(128 * 1024 * 1024)).toBe("128 MB");
  });
});

describe("formatExpiry", () => {
  const now = 1_700_000_000_000;
  it("returns null without an expiry", () => {
    expect(formatExpiry(null, now)).toBeNull();
  });
  it("counts hours and minutes", () => {
    expect(formatExpiry(now + 6 * 3_600_000, now)).toBe("6h left");
    expect(formatExpiry(now + 30 * 60_000, now)).toBe("30m left");
  });
  it("reports expiry in the past", () => {
    expect(formatExpiry(now - 1, now)).toBe("Expired");
  });
});

describe("small helpers", () => {
  it("formats counts with singular and plural", () => {
    expect(formatCount(1, "status")).toBe("1 status");
    expect(formatCount(3, "status")).toBe("3 statuses");
  });
  it("leaves adjective-like nouns invariant when a plural is given", () => {
    expect(formatCount(2, "selected", "selected")).toBe("2 selected");
  });
});
