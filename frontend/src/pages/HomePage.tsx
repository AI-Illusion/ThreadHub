import { useEffect, useState } from "react";
import AppLayout from "@/components/layout/AppLayout";
import MainHeader from "@/components/layout/MainHeader";
import CourseCard from "@/components/cards/CourseCard";
import LikeFavBar from "@/components/common/LikeFavBar";
import { knowpostService } from "@/services/knowpostService";
import AuthStatus from "@/features/auth/AuthStatus";
import styles from "./HomePage.module.css";

import { Link } from "react-router-dom";
import { useAuth } from "@/context/AuthContext";
import type { FeedItem } from "@/types/knowpost";

export const ArticleList = ({ saved = false }: { saved?: boolean }) => {
  const [items, setItems] = useState<FeedItem[]>([]);
  const [page, setPage] = useState(1);
  const [next, setNext] = useState(1);
  const [more, setMore] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let cancelled = false;
    const run = async () => {
      setLoading(true);
      setError("");
      try {
        const batch: FeedItem[] = [];
        let current = page;
        let hasMore = false;
        do {
          const resp = await knowpostService.feed(current, 20);
          if (cancelled) return;
          batch.push(...resp.items.filter(item => !saved || item.faved));
          hasMore = resp.hasMore && resp.items.length > 0;
          current++;
        } while (saved && hasMore && current < page + 5 && batch.length < 20);
        setItems(prev => Array.from(new Map([...prev, ...batch].map(x => [x.id, x])).values()));
        setNext(current);
        setMore(hasMore);
      } catch (err) {
        if (!cancelled) setError(err instanceof Error ? err.message : "加载失败");
      } finally {
        if (!cancelled) setLoading(false);
      }
    };
    void run();
    return () => { cancelled = true; };
  }, [page, saved, attempt]);

  return (
    <>
      <div className={styles.masonry}>
        {items.map(item => (
          <div key={item.id} className={styles.masonryItem}>
            <CourseCard
              id={item.id}
              title={item.title}
              summary={item.description ?? ""}
              tags={item.tags ?? []}
              authorTags={(() => {
                try {
                  return item.tagJson ? (JSON.parse(item.tagJson) as unknown[]).filter((t) => typeof t === "string") as string[] : [];
                } catch {
                  return [];
                }
              })()}
              teacher={{ name: item.authorNickname, avatarUrl: item.authorAvatar ?? item.authorAvator }}
              coverImage={item.coverImage}
                to={`/post/${item.id}`}
              footerExtra={<LikeFavBar entityId={item.id} compact initialCounts={{ like: item.likeCount ?? 0, fav: item.favoriteCount ?? 0 }} initialState={{ liked: item.liked, faved: item.faved }} />}
            />
          </div>
        ))}
      </div>
      <div style={{ textAlign: "center", padding: "16px 0 32px" }} aria-live="polite">
        {loading ? "加载中…" : error ? (
          <><p>{error}</p><button className="ghost-button" onClick={() => setAttempt(n => n + 1)}>重试</button></>
        ) : more ? (
          <button className="ghost-button" onClick={() => setPage(next)}>加载更多</button>
        ) : items.length === 0 ? (
          saved ? <Link to="/">还没有收藏公开文章，去首页看看</Link> : "暂无内容"
        ) : null}
      </div>
    </>
  );
};

const HomePage = () => {
  const { user } = useAuth();
  return (
    <AppLayout header={<MainHeader headline="ThreadHub · 技术社区" rightSlot={<AuthStatus />} />}>
      <ArticleList key={user?.id ?? "guest"} />
    </AppLayout>
  );
};

export default HomePage;
