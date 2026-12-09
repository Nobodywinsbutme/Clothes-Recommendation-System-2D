-- Bảng chứa từng món quần áo, chép từ file seed/items.jsonl.
-- Muốn đổi dữ liệu thì sửa file đó, không sửa trực tiếp trong bảng.
create table catalog_items (
    id            bigint       not null,   -- lấy từ file, trùng với id bên Qdrant (không tự tăng)
    image         varchar(255) not null,
    category      varchar(64)  not null,
    category_type varchar(16)  not null,
    attributes    json         not null,   -- danh sách đặc điểm, ví dụ ["summer", "long sleeve"]
    color         varchar(32)  not null,
    primary key (id),
    key idx_catalog_items_category (category)
) engine=InnoDB default charset=utf8mb4 collate=utf8mb4_0900_ai_ci;

-- Ghi lại lần nạp file gần nhất.
-- Lần khởi động sau, nếu file không đổi thì bỏ qua, khỏi nạp lại.
create table catalog_sync (
    id            tinyint     not null,    -- luôn là 1, bảng chỉ có một dòng
    source_sha256 char(64)    not null,    -- "dấu vân tay" của file, file đổi thì giá trị này đổi
    item_count    int         not null,
    loaded_at     datetime(6) not null,
    primary key (id)
) engine=InnoDB default charset=utf8mb4 collate=utf8mb4_0900_ai_ci;
