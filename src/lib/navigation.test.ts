import { goto } from "$app/navigation";
import { beforeEach, describe, expect, it, vi } from "vitest";
import {
    backToStatuses,
    clearViewerFromStatuses,
    markViewerFromStatuses,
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

    it("resets closing when the fallback goto rejects", async () => {
        vi.mocked(goto).mockRejectedValueOnce(new Error("aborted"));
        backToStatuses();
        await Promise.resolve();
        await Promise.resolve();
        backToStatuses();
        expect(goto).toHaveBeenCalledTimes(2);
        expect(back).not.toHaveBeenCalled();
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
