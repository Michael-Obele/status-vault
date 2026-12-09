import { goto } from "$app/navigation";
import { beforeEach, describe, expect, it, vi } from "vitest";
import {
    backToStatuses,
    clearViewerFromStatuses,
    consumePendingScrollKey,
    markViewerFromStatuses,
    noteViewerKey,
} from "./navigation";

vi.mock("$app/navigation", () => ({ goto: vi.fn().mockResolvedValue(undefined) }));

const back = vi.fn();
vi.stubGlobal("history", { back });

beforeEach(() => {
    vi.clearAllMocks();
    clearViewerFromStatuses();
});

describe("backToStatuses", () => {
    it("uses history.back once when marked; repeat close is a no-op until re-marked", () => {
        markViewerFromStatuses();
        backToStatuses();
        backToStatuses();
        expect(back).toHaveBeenCalledTimes(1);
        expect(goto).not.toHaveBeenCalled();

        markViewerFromStatuses();
        backToStatuses();
        expect(back).toHaveBeenCalledTimes(2);
        expect(goto).not.toHaveBeenCalled();
    });

    it("resets closing and clears pending when the fallback goto rejects", async () => {
        noteViewerKey("a");
        noteViewerKey("b");
        vi.mocked(goto).mockRejectedValueOnce(new Error("aborted"));
        backToStatuses();
        await Promise.resolve();
        await Promise.resolve();
        expect(consumePendingScrollKey()).toBeNull();
        backToStatuses();
        expect(goto).toHaveBeenCalledTimes(2);
        expect(back).not.toHaveBeenCalled();
    });

    it("markViewerFromStatuses clears a pending scroll key", () => {
        markViewerFromStatuses();
        noteViewerKey("a");
        noteViewerKey("b");
        backToStatuses();
        markViewerFromStatuses();
        expect(consumePendingScrollKey()).toBeNull();
    });

    it("sets no pending scroll key when the viewed key never changed", () => {
        markViewerFromStatuses();
        noteViewerKey("a");
        noteViewerKey("a");
        backToStatuses();
        expect(consumePendingScrollKey()).toBeNull();
    });

    it("pending scroll key is the last swiped-to key, consumed once", () => {
        markViewerFromStatuses();
        noteViewerKey("a");
        noteViewerKey("b");
        backToStatuses();
        expect(consumePendingScrollKey()).toBe("b");
        expect(consumePendingScrollKey()).toBeNull();
    });

    it("clearViewerFromStatuses does not clear the pending scroll key", () => {
        markViewerFromStatuses();
        noteViewerKey("a");
        noteViewerKey("b");
        backToStatuses();
        clearViewerFromStatuses();
        expect(consumePendingScrollKey()).toBe("b");
    });

    it("falls back to a replace goto when unmarked or after clear", () => {
        backToStatuses();
        markViewerFromStatuses();
        clearViewerFromStatuses();
        backToStatuses();
        expect(back).not.toHaveBeenCalled();
        expect(goto).toHaveBeenCalledTimes(2);
        expect(goto).toHaveBeenCalledWith("/statuses", { replace: true });
    });
});
