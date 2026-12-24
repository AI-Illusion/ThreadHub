export type RelationStatusResponse = {
  following: boolean;
  followedBy: boolean;
  mutual: boolean;
};

export type RelationCountersResponse = {
  followings: number;
  followers: number;
  posts: number;
  likedPosts: number;
  favedPosts: number;
};

export type RelationListItem = {
  id: string;
  nickname: string;
  avatar: string | null;
};

export type RelationPage = {
  list: RelationListItem[];
  nextCursor: string | null;
  hasMore: boolean;
};
