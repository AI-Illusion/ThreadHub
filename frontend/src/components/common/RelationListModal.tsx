import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import styles from "./RelationListModal.module.css";
import { relationService } from "@/services/relationService";
import { useAuth } from "@/context/AuthContext";
import type { RelationListItem } from "@/types/relation";

type Mode = "following" | "followers";

type RelationListModalProps = {
  open: boolean;
  onClose: () => void;
  userId: number;
  mode: Mode;
};

const initialLimit = 20;

const initialChar = (name?: string, id?: string) =>
  (name?.trim().charAt(0).toUpperCase() || String(id ?? "").trim().charAt(0).toUpperCase() || "?");

const RelationListModal = ({ open, onClose, userId, mode }: RelationListModalProps) => {
  const title = useMemo(() => (mode === "following" ? "关注列表" : "粉丝列表"), [mode]);
  const { tokens } = useAuth();
  const [profiles, setProfiles] = useState<RelationListItem[]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const request = useRef<AbortController | null>(null);
  const accessToken = tokens?.accessToken;

  const fetchPage = useCallback(async (before: string | null) => {
    if (!accessToken) {
      setError("请登录后查看列表");
      return;
    }
    if (request.current) return;
    const controller = new AbortController();
    request.current = controller;
    setLoading(true);
    setError(null);
    try {
      const page = await relationService.page(mode, userId, initialLimit, before, accessToken, controller.signal);
      if (controller.signal.aborted) return;
      setProfiles(prev => before ? [...prev, ...page.list] : page.list);
      setCursor(page.hasMore ? page.nextCursor : null);
    } catch (e) {
      if (!controller.signal.aborted) {
        setError(e instanceof Error ? e.message : "加载失败");
      }
    } finally {
      if (request.current === controller) {
        request.current = null;
        setLoading(false);
      }
    }
  }, [accessToken, mode, userId]);

  useEffect(() => {
    if (!open) return;
    setProfiles([]);
    setCursor(null);
    setLoading(false);
    void fetchPage(null);
    return () => {
      request.current?.abort();
      request.current = null;
    };
  }, [open, fetchPage]);

  if (!open) return null;

  return (
    <div className={styles._overlay_1q1ln_1} onClick={onClose}>
      <div className={styles._modal_1q1ln_12} onClick={e => e.stopPropagation()}>
        <div className={styles._header_1q1ln_24}>
          <span className={styles._title_1q1ln_32}>{title}</span>
          <button className={styles._close_1q1ln_38} onClick={onClose}>关闭</button>
        </div>
        <div className={styles._body_1q1ln_46}>
          {error ? <div className={styles._error_1q1ln_106}>{error}</div> : null}
          {profiles.length === 0 && !loading && !error ? (
            <div className={styles._empty_1q1ln_101}>暂无数据</div>
          ) : (
            <div className={styles._list_1q1ln_52}>
              {profiles.map((p) => (
                <div key={p.id} className={styles._item_1q1ln_59}>
                  {p.avatar ? (
                    <img className={styles._avatar_1q1ln_69} src={p.avatar} alt={p.nickname} />
                  ) : (
                    <div className={styles._avatar_1q1ln_69}>{initialChar(p.nickname, p.id)}</div>
                  )}
                  <div className={styles._name_1q1ln_80}>{p.nickname || "ThreadHub 用户"}</div>
                </div>
              ))}
            </div>
          )}
        </div>
        <div className={styles._footer_1q1ln_85}>
          <button className={styles._more_1q1ln_93} onClick={() => void fetchPage(cursor)} disabled={loading || (!cursor && !error)}>
            {loading ? "加载中..." : error ? "重试" : cursor ? "加载更多" : "没有更多"}
          </button>
        </div>
      </div>
    </div>
  );
};

export default RelationListModal;