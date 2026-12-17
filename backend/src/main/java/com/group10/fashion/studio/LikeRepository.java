package com.group10.fashion.studio;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Tim, lượt xem và độ phổ biến. Mỗi bảng có khóa chính (người, đích) nên ghi lại lần hai
// chỉ là không làm gì, còn xóa thứ không có cũng không lỗi.
@Repository
public class LikeRepository {

    private final JdbcTemplate jdbc;

    public LikeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void loveLook(long userId, String lookId, Instant now) {
        jdbc.update("""
            insert into look_likes (user_id, look_id, created_at) values (?, ?, ?)
            on duplicate key update created_at = created_at""", userId, lookId, Timestamp.from(now));
    }

    public void unloveLook(long userId, String lookId) {
        jdbc.update("delete from look_likes where user_id = ? and look_id = ?", userId, lookId);
    }

    public void loveSample(long userId, String sampleId, Instant now) {
        jdbc.update("""
            insert into sample_likes (user_id, sample_id, created_at) values (?, ?, ?)
            on duplicate key update created_at = created_at""", userId, sampleId, Timestamp.from(now));
    }

    public void unloveSample(long userId, String sampleId) {
        jdbc.update("delete from sample_likes where user_id = ? and sample_id = ?", userId, sampleId);
    }

    public void impression(long userId, String lookId, Instant now) {
        jdbc.update("""
            insert into look_impressions (user_id, look_id, created_at) values (?, ?, ?)
            on duplicate key update created_at = created_at""", userId, lookId, Timestamp.from(now));
    }

    /** id các look và look mẫu mà người này đang tim */
    public List<String> liked(long userId) {
        return jdbc.queryForList("""
            select look_id from look_likes where user_id = ?
            union all
            select sample_id from sample_likes where user_id = ?""", String.class, userId, userId);
    }

    /** số người tim từng look mẫu; mẫu chưa ai tim thì không có trong kết quả */
    public Map<String, Integer> sampleCounts() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        jdbc.query("select sample_id, count(*) from sample_likes group by sample_id order by sample_id",
            rs -> { counts.put(rs.getString(1), rs.getInt(2)); });
        return counts;
    }

    /**
     * Điểm cộng cho ai-service theo từng món ("item:<id>") và từng bộ ("pair:<id>-<id>").
     * Điểm = số người đã tim / (10 + số người đã tương tác: chủ look, người xem, người tim).
     * Số 10 để một look mới có 1 người xem, 1 tim không bị đẩy lên quá cao.
     */
    public Map<String, Double> popularity() {
        Map<String, Double> bonus = new LinkedHashMap<>();
        jdbc.query("""
            with keyed as (
                select look_id, concat('item:', item_id) as k from look_items
                union all
                select look_id, concat('pair:', group_concat(item_id order by position separator '-'))
                from look_items where slot in ('top', 'bottom', 'dress') group by look_id
            ), people as (
                select id as look_id, owner_id as user_id, 0 as loved from looks
                union all select look_id, user_id, 0 from look_impressions
                union all select look_id, user_id, 1 from look_likes
            )
            select k.k,
                   count(distinct case when p.loved = 1 then p.user_id end) as lovers,
                   count(distinct p.user_id) as people
            from keyed k join people p on p.look_id = k.look_id
            group by k.k
            having lovers > 0
            order by k.k""",
            rs -> { bonus.put(rs.getString("k"), rs.getInt("lovers") / (10.0 + rs.getInt("people"))); });
        return bonus;
    }
}
