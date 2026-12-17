package com.group10.fashion.studio;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Mọi câu SQL của looks và look_items. Dùng JdbcTemplate, không dùng JPA,
// vì entity mới sẽ làm Hibernate kiểm thêm bảng và làm hỏng test schema của 001.
@Repository
public class LookRepository {

    /** một món trong look: vị trí, slot và id món trong catalog */
    public record ItemRef(int position, String slot, String itemId) {}

    /** look của chính người hỏi, đủ để sửa (refine) tiếp */
    public record OwnedLook(String id, String answers, String feedback) {}

    /** look lưu với feedback "lasting": feedback của nó và look mà nó đã thay */
    public record Lasting(String feedback, String replacedId) {}

    /** một dòng trên board */
    public record BoardRow(String id, long ownerId, String author, String title, String description,
                           Instant createdAt, boolean saved, boolean shared, int likes) {}

    public record NewLook(String id, long ownerId, String title, String answers, String feedback,
                          String replacesId, boolean lasting, Instant createdAt, List<ItemRef> items) {}

    private final JdbcTemplate jdbc;

    public LookRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(NewLook look) {
        jdbc.update("""
            insert into looks (id, owner_id, title, description, answers, feedback, replaces_id, lasting, created_at)
            values (?, ?, ?, null, ?, ?, ?, ?, ?)""",
            look.id(), look.ownerId(), look.title(), look.answers(), look.feedback(),
            look.replacesId(), look.lasting(), Timestamp.from(look.createdAt()));
        for (ItemRef item : look.items()) {
            jdbc.update("insert into look_items (look_id, position, slot, item_id) values (?, ?, ?, ?)",
                look.id(), item.position(), item.slot(), item.itemId());
        }
    }

    public Optional<OwnedLook> findOwned(String id, long ownerId) {
        return jdbc.query("select id, answers, feedback from looks where id = ? and owner_id = ?",
                (rs, i) -> new OwnedLook(rs.getString("id"), rs.getString("answers"), rs.getString("feedback")),
                id, ownerId)
            .stream().findFirst();
    }

    public boolean owns(String id, long ownerId) {
        Integer n = jdbc.queryForObject("select count(*) from looks where id = ? and owner_id = ?",
            Integer.class, id, ownerId);
        return n != null && n > 0;
    }

    /**
     * Cặp món ("áo-quần" hoặc "đầm") của look này và mọi look nó đã thay trước đó,
     * để ai-service không gợi ý lại bộ người dùng đã chê.
     */
    public List<String> chainPairs(String lookId, long ownerId) {
        return jdbc.queryForList("""
            with recursive chain (id, replaces_id) as (
                select id, replaces_id from looks where id = ? and owner_id = ?
                union all
                select l.id, l.replaces_id from looks l join chain c on l.id = c.replaces_id
                where l.owner_id = ?
            )
            select group_concat(i.item_id order by i.position separator '-')
            from chain c join look_items i on i.look_id = c.id
            where i.slot in ('top', 'bottom', 'dress')
            group by c.id""", String.class, lookId, ownerId, ownerId);
    }

    public List<Lasting> lasting(long ownerId) {
        return jdbc.query("""
            select feedback, replaces_id from looks
            where owner_id = ? and lasting = true and replaces_id is not null
            order by created_at, id""",
            (rs, i) -> new Lasting(rs.getString("feedback"), rs.getString("replaces_id")), ownerId);
    }

    /** món của nhiều look cùng lúc, mỗi look theo thứ tự vị trí (áo trước, quần sau) */
    public Map<String, List<ItemRef>> items(Collection<String> lookIds) {
        Map<String, List<ItemRef>> byLook = new HashMap<>();
        if (lookIds.isEmpty()) {
            return byLook;
        }
        String marks = String.join(",", Collections.nCopies(lookIds.size(), "?"));
        jdbc.query("select look_id, position, slot, item_id from look_items where look_id in (" + marks + ")"
                + " order by look_id, position",
            (ResultSet rs) -> {
                byLook.computeIfAbsent(rs.getString("look_id"), k -> new ArrayList<>())
                    .add(new ItemRef(rs.getInt("position"), rs.getString("slot"), rs.getString("item_id")));
            },
            lookIds.toArray());
        return byLook;
    }

    /** lưu lần đầu thì ghi thời điểm lưu; lưu lại chỉ đổi tên và mô tả */
    public int save(String id, long ownerId, String title, String description, Instant now) {
        return jdbc.update("""
            update looks set title = ?, description = ?, saved_at = coalesce(saved_at, ?)
            where id = ? and owner_id = ?""",
            title, description, Timestamp.from(now), id, ownerId);
    }

    /** chỉ chia sẻ được look đã lưu; trả về số dòng đổi (0 = không được) */
    public int share(String id, long ownerId, Instant now) {
        return jdbc.update("""
            update looks set shared_at = coalesce(shared_at, ?)
            where id = ? and owner_id = ? and saved_at is not null""",
            Timestamp.from(now), id, ownerId);
    }

    /**
     * look đã chia sẻ của mọi người + look của người xem đã lưu hoặc đã tim (mục "Loved");
     * viewerId null = chưa đăng nhập. Tim không đổi thứ tự, frontend tự xếp "Most loved".
     */
    public List<BoardRow> board(Long viewerId) {
        return jdbc.query("""
            select l.id, l.owner_id, u.display_name, l.title, l.description, l.created_at,
                   l.saved_at is not null as saved, l.shared_at is not null as shared,
                   (select count(*) from look_likes k where k.look_id = l.id) as likes
            from looks l join users u on u.id = l.owner_id
            where l.shared_at is not null
               or (l.owner_id = ? and (l.saved_at is not null
                   or exists (select 1 from look_likes k where k.look_id = l.id and k.user_id = ?)))
            order by coalesce(l.shared_at, l.saved_at, l.created_at) desc, l.id""",
            this::boardRow, viewerId, viewerId);
    }

    /** look của chính người này hoặc đã chia sẻ: được tim và được ghi lượt xem */
    public boolean visibleTo(String id, long userId) {
        Integer n = jdbc.queryForObject(
            "select count(*) from looks where id = ? and (owner_id = ? or shared_at is not null)",
            Integer.class, id, userId);
        return n != null && n > 0;
    }

    private BoardRow boardRow(ResultSet rs, int row) throws SQLException {
        return new BoardRow(
            rs.getString("id"),
            rs.getLong("owner_id"),
            rs.getString("display_name"),
            rs.getString("title"),
            rs.getString("description"),
            rs.getTimestamp("created_at").toInstant(),
            rs.getBoolean("saved"),
            rs.getBoolean("shared"),
            rs.getInt("likes"));
    }
}
