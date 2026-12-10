-- Mỗi lần gợi ý tạo ra một look. Look chưa lưu là nháp riêng của người dùng,
-- chỉ hiện lên board khi đã lưu (chủ xem) hoặc đã chia sẻ (mọi người xem).
create table looks (
    id          char(36)     not null,               -- uuid, cũng là id frontend thấy
    owner_id    bigint       not null,
    title       varchar(80)  not null,
    description varchar(300) null,                   -- null = tự ghép từ các món, không lưu bản sao
    answers     json         not null,               -- câu trả lời đã gửi cho ai-service
    feedback    json         not null,               -- {} nếu là gợi ý mới, không phải sửa look cũ
    replaces_id char(36)     null,                   -- look cũ mà look này thay thế khi người dùng sửa
    lasting     boolean      not null default false, -- feedback này có dùng cho các lần gợi ý sau không
    created_at  datetime(6)  not null,
    saved_at    datetime(6)  null,                   -- giữ lần lưu đầu tiên
    shared_at   datetime(6)  null,
    primary key (id),
    key idx_looks_owner_saved (owner_id, saved_at),
    key idx_looks_shared (shared_at),
    key idx_looks_owner_lasting (owner_id, lasting),
    constraint fk_looks_owner foreign key (owner_id) references users (id),
    constraint fk_looks_replaces foreign key (replaces_id) references looks (id)
) engine=InnoDB default charset=utf8mb4 collate=utf8mb4_0900_ai_ci;

-- Các món trong một look: áo + quần, hoặc chỉ một chiếc đầm.
-- Chi tiết món (ảnh, màu, ...) đọc từ catalog_items, không chép sang đây.
create table look_items (
    look_id  char(36)    not null,
    position tinyint     not null,                  -- 0 = áo hoặc đầm, 1 = quần/váy
    slot     varchar(10) not null,                  -- top, bottom hoặc dress, do ai-service quyết định
    item_id  bigint      not null,
    primary key (look_id, position),
    key idx_look_items_item (item_id),
    constraint fk_look_items_look foreign key (look_id) references looks (id) on delete cascade,
    -- khóa ngoại: DB không cho một look trỏ tới món không có trong catalog
    constraint fk_look_items_item foreign key (item_id) references catalog_items (id)
) engine=InnoDB default charset=utf8mb4 collate=utf8mb4_0900_ai_ci;
