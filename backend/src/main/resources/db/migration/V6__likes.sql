-- Tim (love) và lượt xem (impression) của người dùng.
-- Khóa chính (người, look) nên mỗi người chỉ có một tim cho một look, kể cả khi bấm hai lần cùng lúc.
-- Bảng studio_* của Kiên giữ nguyên, không chuyển dữ liệu sang (quyết định Q3 của 006).

create table look_likes (
    user_id    bigint      not null,
    look_id    char(36)    not null,
    created_at datetime(6) not null,
    primary key (user_id, look_id),
    index idx_look_likes_look (look_id),                 -- đếm số tim của một look
    constraint fk_look_likes_user foreign key (user_id) references users (id),
    -- ứng dụng không xóa look, nhưng xóa look thì tim của nó cũng không còn ý nghĩa
    constraint fk_look_likes_look foreign key (look_id) references looks (id) on delete cascade
) engine = InnoDB default charset = utf8mb4 collate = utf8mb4_0900_ai_ci;

-- 7 look mẫu cố định của frontend (look-1 … look-7) không có trong bảng looks
create table sample_likes (
    user_id    bigint      not null,
    sample_id  varchar(10) character set ascii collate ascii_bin not null,  -- so đúng hoa thường: LOOK-3 không phải look-3
    created_at datetime(6) not null,
    primary key (user_id, sample_id),
    index idx_sample_likes_sample (sample_id),
    constraint fk_sample_likes_user foreign key (user_id) references users (id),
    constraint ck_sample_likes_id check (sample_id regexp '^look-[1-7]$')
) engine = InnoDB default charset = utf8mb4 collate = utf8mb4_0900_ai_ci;

-- ai đã thấy look nào; dùng để tính độ phổ biến gửi cho ai-service
create table look_impressions (
    user_id    bigint      not null,
    look_id    char(36)    not null,
    created_at datetime(6) not null,
    primary key (user_id, look_id),
    index idx_look_impressions_look (look_id),
    constraint fk_look_impressions_user foreign key (user_id) references users (id),
    constraint fk_look_impressions_look foreign key (look_id) references looks (id) on delete cascade
) engine = InnoDB default charset = utf8mb4 collate = utf8mb4_0900_ai_ci;
