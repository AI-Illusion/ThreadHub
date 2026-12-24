import { apiFetch } from "./apiClient";
import type { RelationStatusResponse, RelationCountersResponse, RelationPage } from "@/types/relation";
import type { ProfileResponse } from "@/types/profile";

const RELATION_PREFIX = "/api/v1/relation";

export const relationService = {
  page: (mode: "following" | "followers", userId: number, limit: number,
         cursor: string | null, accessToken: string, signal: AbortSignal) => {
    const params = new URLSearchParams({ userId: String(userId), limit: String(limit) });
    if (cursor) params.set("cursor", cursor);
    return apiFetch<RelationPage>(`${RELATION_PREFIX}/${mode}/page?${params}`, { accessToken, signal });
  },

  follow: (toUserId: number, accessToken: string) =>
    apiFetch<boolean>(`${RELATION_PREFIX}/follow?toUserId=${toUserId}`, {
      method: "POST",
      accessToken
    }),

  unfollow: (toUserId: number, accessToken: string) =>
    apiFetch<boolean>(`${RELATION_PREFIX}/unfollow?toUserId=${toUserId}`, {
      method: "POST",
      accessToken
    }),

  status: (toUserId: number, accessToken: string) =>
    apiFetch<RelationStatusResponse>(`${RELATION_PREFIX}/status?toUserId=${toUserId}`, {
      accessToken
    }),

  following: (userId: number, limit = 20, offset = 0, cursor?: number, accessToken?: string) => {
    const params = new URLSearchParams({ userId: String(userId), limit: String(limit), offset: String(offset) });
    if (typeof cursor === "number") params.set("cursor", String(cursor));
    return apiFetch<ProfileResponse[]>(`${RELATION_PREFIX}/following?${params.toString()}`, {
      accessToken: accessToken ?? null
    });
  },

  followers: (userId: number, limit = 20, offset = 0, cursor?: number, accessToken?: string) => {
    const params = new URLSearchParams({ userId: String(userId), limit: String(limit), offset: String(offset) });
    if (typeof cursor === "number") params.set("cursor", String(cursor));
    return apiFetch<ProfileResponse[]>(`${RELATION_PREFIX}/followers?${params.toString()}`, {
      accessToken: accessToken ?? null
    });
  },

  counters: (userId: number, accessToken: string) =>
    apiFetch<RelationCountersResponse>(`${RELATION_PREFIX}/counter?userId=${userId}`, {
      accessToken
    })
};