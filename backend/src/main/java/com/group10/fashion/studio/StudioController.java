package com.group10.fashion.studio;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group10.fashion.user.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

@RestController
@RequestMapping("/api/studio")
public class StudioController {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final UserRepository users;
    private final RestClient ai;

    public StudioController(JdbcTemplate db, ObjectMapper json, UserRepository users,
                            @Value("${app.ai-service.url}") String aiUrl) {
        this.db = db;
        this.json = json;
        this.users = users;
        var transport = java.net.http.HttpClient.newBuilder()
                .version(java.net.http.HttpClient.Version.HTTP_1_1).build();
        this.ai = RestClient.builder().baseUrl(aiUrl)
                .requestFactory(new org.springframework.http.client.JdkClientHttpRequestFactory(transport)).build();
    }

    private long viewer(Authentication auth) {
        return auth == null ? -1 : users.findByEmail(auth.getName()).orElseThrow().getId();
    }

    private JsonNode parse(String input) {
        try { return json.readTree(input); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    private String encode(Object input) {
        return json.valueToTree(input).toString();
    }

    public record Look(String id, String title, String author, JsonNode items, String createdAt,
                       boolean mine, boolean saved, boolean shared, long likes) {}
    public record Studio(List<Look> looks, List<String> liked, Map<String,Long> sampleCounts) {}
    public record Suggest(@NotNull @Size(max=25) Map<String,List<String>> answers, UUID previousId,
                          @Size(max=25) Map<String,List<String>> feedback) {}
    public record Name(@NotBlank @Size(max=80) String title) {}
    public record Love(boolean liked) {}

    public record BrowserLook(@NotNull UUID id, @NotNull @Pattern(regexp="look-[1-7]") String outfitId,
                              @NotBlank @Size(max=80) String title, @NotNull java.time.Instant createdAt) {}
    public record BrowserWardrobe(@NotNull List<@Valid BrowserLook> saved, @NotNull List<String> liked) {}

    @Transactional
    @PostMapping("/import")
    public Map<String,Boolean> importWardrobe(Authentication auth, @Valid @RequestBody BrowserWardrobe browser) {
        long uid = viewer(auth);
        Map<String,String> ids = new HashMap<>();
        for (BrowserLook look : browser.saved()) {
            String id = UUID.nameUUIDFromBytes((uid + ":" + look.id())
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            ids.put("saved-" + look.id(), id);
            var created = java.sql.Timestamp.from(look.createdAt());
            db.update("""
                    INSERT INTO studio_looks(id,owner_id,title,items,answers,feedback,pair_key,created_at,saved_at)
                    VALUES(?,?,?,?,'{}','{}',?,?,?) ON DUPLICATE KEY UPDATE id=id
                    """, id, uid, look.title(), encode(List.of(Map.of("sampleId",look.outfitId()))),
                    look.outfitId(), created, created);
        }
        for (String oldKey : browser.liked()) {
            String key=ids.getOrDefault(oldKey,oldKey.matches("look-[1-7]") ? oldKey : null);
            if (key!=null) db.update("INSERT INTO studio_loves(user_id,look_key) VALUES(?,?) ON DUPLICATE KEY UPDATE look_key=look_key",uid,key);
        }
        return Map.of("imported",true);
    }

    @GetMapping
    public Studio studio(Authentication auth) {
        long uid = viewer(auth);
        var likes = db.queryForList("SELECT look_key FROM studio_loves WHERE user_id=?", String.class, uid);
        Map<String,Long> counts = new HashMap<>();
        db.query("SELECT look_key, COUNT(*) n FROM studio_loves WHERE look_key LIKE 'look-%' GROUP BY look_key",
                rs -> { counts.put(rs.getString(1), rs.getLong(2)); });
        var looks = db.query("""
            SELECT s.*, u.display_name, (SELECT COUNT(*) FROM studio_loves l WHERE l.look_key=s.id) likes
            FROM studio_looks s JOIN users u ON u.id=s.owner_id
            WHERE s.shared_at IS NOT NULL OR (s.owner_id=? AND (s.saved_at IS NOT NULL OR
                EXISTS (SELECT 1 FROM studio_loves l WHERE l.look_key=s.id AND l.user_id=?)))
            ORDER BY COALESCE(s.shared_at,s.saved_at,s.created_at) DESC, s.id
            """, (rs,n) -> new Look(rs.getString("id"), rs.getString("title"), rs.getString("display_name"),
                parse(rs.getString("items")), rs.getTimestamp("created_at").toInstant().toString(), rs.getLong("owner_id")==uid,
                rs.getTimestamp("saved_at")!=null, rs.getTimestamp("shared_at")!=null, rs.getLong("likes")), uid,uid);
        return new Studio(looks, likes, counts);
    }

    @PostMapping("/suggest")
    @Transactional
    public Look suggest(Authentication auth, @Valid @RequestBody Suggest body) {
        long uid = viewer(auth);
        Map<String,Object> input = new HashMap<>();
        input.put("answers", body.answers());
        var feedback = body.feedback()==null ? Map.of() : body.feedback();
        input.put("feedback", feedback);
        if (body.previousId()!=null) {
            var previous = db.queryForList("SELECT items, answers FROM studio_looks WHERE id=? AND owner_id=?",
                    body.previousId().toString(), uid);
            if (previous.isEmpty()) throw missing();
            input.put("previous", parse(previous.get(0).get("items").toString()));
            input.put("answers", parse(previous.get(0).get("answers").toString()));
            input.put("priorPairs", db.queryForList("""
                WITH RECURSIVE chain(id,pair_key) AS (
                    SELECT id,pair_key FROM studio_looks WHERE id=? AND owner_id=?
                    UNION ALL
                    SELECT p.id,p.pair_key FROM chain c JOIN studio_replacements r ON r.child_id=c.id
                    JOIN studio_looks p ON p.id=r.parent_id WHERE p.owner_id=?
                ) SELECT pair_key FROM chain
                """, String.class, body.previousId().toString(), uid, uid));
        }
        input.put("preferences", db.query("""
            SELECT p.items,p.pair_key,c.feedback FROM studio_replacements r
            JOIN studio_looks c ON c.id=r.child_id JOIN studio_looks p ON p.id=r.parent_id
            WHERE c.owner_id=? AND r.lasting=TRUE
            """, (rs,n) -> Map.of("items",parse(rs.getString("items")), "pair",rs.getString("pair_key"),
                                   "feedback",parse(rs.getString("feedback"))), uid));
        Map<String,Double> popularity = new HashMap<>();
        db.query("""
            WITH signals AS (
                SELECT id,owner_id,BINARY CONCAT('pair:',pair_key) AS signal_key FROM studio_looks
                UNION ALL
                SELECT s.id,s.owner_id,BINARY CONCAT('item:',i.item_id) FROM studio_looks s
                JOIN JSON_TABLE(s.items,'$[*]' COLUMNS(item_id VARCHAR(40) PATH '$.id')) i ON i.item_id IS NOT NULL
            ), interactions AS (
                SELECT signal_key, owner_id AS uid, 0 AS loved FROM signals
                UNION ALL
                SELECT s.signal_key,i.user_id,0 FROM studio_impressions i JOIN signals s ON s.id=i.look_id
                UNION ALL
                SELECT s.signal_key,l.user_id,1 FROM studio_loves l JOIN signals s ON l.look_key=s.id
            ), accounts AS (
                SELECT signal_key,uid,MAX(loved) loved FROM interactions GROUP BY signal_key,uid
            )
            SELECT signal_key,SUM(loved)/(10.0+COUNT(*)) bonus FROM accounts GROUP BY signal_key HAVING SUM(loved)>0
            """, rs -> { popularity.put(rs.getString(1),rs.getDouble(2)); });
        input.put("popularity", popularity);
        JsonNode items;
        try {
            items = ai.post().uri("/outfits").body(input).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value()==422) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "No matching outfit. Adjust your preferences and try again.");
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Catalog recommendation service unavailable.");
        } catch (ResourceAccessException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Cannot reach the recommendation service.");
        }
        if (items==null || !items.isArray() || items.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        String id=UUID.randomUUID().toString();
        String pair=StreamSupport.stream(items.spliterator(),false).map(i->i.get("id").asText()).collect(Collectors.joining("-"));
        String title=StreamSupport.stream(items.spliterator(),false).map(i->i.get("category").asText()).collect(Collectors.joining(" + "));
        db.update("INSERT INTO studio_looks(id,owner_id,title,items,answers,feedback,pair_key) VALUES(?,?,?,?,?,?,?)",
                id,uid,title,items.toString(),encode(input.get("answers")),encode(feedback),pair);
        if (body.previousId()!=null) {
            db.update("INSERT INTO studio_replacements(child_id,parent_id,lasting) VALUES(?,?,?)",
                    id, body.previousId().toString(), List.of("lasting").equals(feedback.get("persistence")));
        }
        return new Look(id,title,users.findById(uid).orElseThrow().getDisplayName(),items,
                java.time.Instant.now().toString(),true,false,false,0);
    }

    private ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }

    @PutMapping("/{id}/impression")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void impression(Authentication auth, @PathVariable UUID id) {
        long uid=viewer(auth);
        db.update("""
            INSERT INTO studio_impressions(user_id,look_id)
            SELECT ?,id FROM studio_looks WHERE id=? AND (owner_id=? OR shared_at IS NOT NULL)
            ON DUPLICATE KEY UPDATE look_id=studio_impressions.look_id
            """, uid,id.toString(),uid);
    }

    @PutMapping("/{id}/save")
    public Map<String,Boolean> save(Authentication auth,@PathVariable UUID id,@Valid @RequestBody Name name) {
        if (db.update("UPDATE studio_looks SET title=?, saved_at=COALESCE(saved_at,CURRENT_TIMESTAMP(6)) WHERE id=? AND owner_id=?",
                name.title().strip(),id.toString(),viewer(auth))==0) throw missing();
        return Map.of("saved",true);
    }

    @PutMapping("/{id}/share")
    public Map<String,Boolean> share(Authentication auth,@PathVariable UUID id) {
        if (db.update("UPDATE studio_looks SET shared_at=COALESCE(shared_at,CURRENT_TIMESTAMP(6)) WHERE id=? AND owner_id=? AND saved_at IS NOT NULL",
                id.toString(),viewer(auth))==0) throw missing();
        return Map.of("shared",true);
    }

    @Transactional
    @PutMapping("/{id}/love")
    public Love love(Authentication auth,@PathVariable String id,@RequestBody Love body) {
        long uid=viewer(auth);
        if (!id.matches("look-[1-7]") && db.queryForList(
                "SELECT id FROM studio_looks WHERE id=? AND (owner_id=? OR shared_at IS NOT NULL)",String.class,id,uid).isEmpty()) throw missing();
        if (body.liked()) db.update("INSERT INTO studio_loves(user_id,look_key) VALUES(?,?) ON DUPLICATE KEY UPDATE look_key=look_key",uid,id);
        else db.update("DELETE FROM studio_loves WHERE user_id=? AND look_key=?",uid,id);
        return body;
    }
}
