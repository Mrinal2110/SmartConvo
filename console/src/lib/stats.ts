// The counts behind the charts, and the choices that narrow them. The choices are in the address, so a page can be reloaded or sent.
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useCallback, useState } from "react";
import type { Part } from "../components/charts";
import { get, qs } from "./api";
import { POST_TYPES, type PostType } from "./format";
import type { CommunityStats, PeopleStats, PostState, PostStats, TagStats } from "./types";

export type Choice = { type: PostType | ""; hashtag: string; status: PostState; first: string; last: string; days: number };
export const ALL: Choice = { type: "", hashtag: "", status: "ready", first: "", last: "", days: 30 };
export const RANGES = [[7, "7 days"], [30, "30 days"], [91, "3 months"], [364, "1 year"]] as const;

export function readChoice(q: URLSearchParams): Choice {
  const days = Number(q.get("days")), status = q.get("status") as PostState;
  return {
    type: q.get("type") !== "other" && Object.hasOwn(POST_TYPES, q.get("type") ?? "") ? (q.get("type") as PostType) : "", hashtag: q.get("hashtag") ?? "", first: q.get("first") ?? "", last: q.get("last") ?? "",
    status: ["waiting", "hidden", "removed"].includes(status) ? status : "ready", days: RANGES.some(([n]) => n === days) ? days : 30,
  };
}
/** "posts?type=pdf&hashtag=science", without what is as usual. */
export const postsAt = (c: Partial<Choice>) => `posts${qs(Object.fromEntries(Object.entries(c).filter(([k, v]) => v !== ALL[k as keyof Choice])))}`;
/** Whether something besides the usual is chosen: only then is there a list worth reading. The range only sets the chart. */
export const chosen = (c: Choice) => !!(c.type || c.hashtag || c.first || c.status !== "ready");

/** The choice, kept in the address without adding a page to go back through. */
export function useChoice(start: URLSearchParams) {
  const [c, set] = useState(() => readChoice(start));
  const pick = useCallback((x: Partial<Choice>) => set((was) => {
    const now = { ...was, ...x };
    try { history.replaceState(null, "", `#${postsAt(now)}`); } catch { /* the page works without it */ }
    return now;
  }), []);
  return [c, pick] as const;
}

const often = { placeholderData: keepPreviousData, refetchInterval: 5 * 60_000 };
export const usePostStats = (c: Choice) => useQuery({ queryKey: ["stats", "posts", c], queryFn: () => get<PostStats>(`/stats/posts${qs(c)}`), ...often });
export const useTagStats = () => useQuery({ queryKey: ["stats", "hashtags"], queryFn: () => get<TagStats>("/stats/hashtags"), ...often });
export const useCommunityStats = () => useQuery({ queryKey: ["stats", "communities"], queryFn: () => get<CommunityStats>("/stats/communities"), ...often });
export const usePeopleStats = (admin: boolean) => useQuery({ queryKey: ["stats", "people"], queryFn: () => get<PeopleStats>("/stats/people"), enabled: admin, ...often });

export const typeParts = (s: PostStats): Part[] => s.types.map((t) => ({ key: t.type, name: POST_TYPES[t.type][0], color: POST_TYPES[t.type][1], value: t.count }));
