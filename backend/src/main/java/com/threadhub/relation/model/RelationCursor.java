package com.threadhub.relation.model;

import com.threadhub.common.exception.BusinessException;
import com.threadhub.common.exception.ErrorCode;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Locale;

/** 与 MySQL DATETIME(3) 精度一致。定长编码让 Redis 字典序与数据库的双列排序一致。 */
public record RelationCursor(LocalDateTime createdAt, long userId) {
    private static final DateTimeFormatter TIME = DateTimeFormatter
            .ofPattern("uuuuMMddHHmmssSSS", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    public String encode() {
        return TIME.format(createdAt) + ":" + String.format(Locale.ROOT, "%019d", userId);
    }

    public static RelationCursor parse(String token) {
        if (token != null && token.matches("[0-9]{17}:[0-9]{19}")) {
            try {
                return new RelationCursor(LocalDateTime.parse(token.substring(0, 17), TIME),
                        Long.parseLong(token.substring(18)));
            } catch (DateTimeException | NumberFormatException ignored) {
                // 统一返回请求参数错误。
            }
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "无效的关系列表游标");
    }
}
