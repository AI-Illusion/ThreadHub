import { Link } from "react-router-dom";
import AppLayout from "@/components/layout/AppLayout";
import MainHeader from "@/components/layout/MainHeader";
import AuthStatus from "@/features/auth/AuthStatus";
import { useAuth } from "@/context/AuthContext";
import { ArticleList } from "./HomePage";
import styles from "./LearningPage.module.css";

const LearningPage = () => {
  const { user, isLoading } = useAuth();
  return (
    <AppLayout header={<MainHeader headline="我的学习" subtitle="收藏的公开文章" rightSlot={<AuthStatus />} />}>
      {user ? <ArticleList saved key={user.id} /> : (
        <div className={styles.emptyCard}>
          {isLoading ? "加载中…" : <Link className="ghost-button" to="/login">登录后查看收藏</Link>}
        </div>
      )}
    </AppLayout>
  );
};

export default LearningPage;
