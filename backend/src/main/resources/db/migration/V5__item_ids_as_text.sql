-- Id của Qdrant là số từ 0 tới 2^64−1, vượt kiểu bigint có dấu (131 món all_outfits lớn hơn 2^63−1).
-- Lưu dạng chữ số chuẩn: không dấu, không có số 0 đứng đầu, nên mỗi món chỉ có một cách viết.
-- V3, V4 đã push nên không sửa; đổi kiểu ở đây. Giá trị cũ giữ nguyên chữ số (13 thành '13').

-- MySQL không cho đổi kiểu cột đang bị khóa ngoại tham chiếu, nên gỡ ra trước rồi gắn lại.
alter table look_items drop foreign key fk_look_items_item;

alter table catalog_items
    modify id varchar(20) character set ascii collate ascii_bin not null,
    add constraint ck_catalog_items_id check (id regexp '^(0|[1-9][0-9]{0,19})$');

alter table look_items
    modify item_id varchar(20) character set ascii collate ascii_bin not null;

alter table look_items
    add constraint fk_look_items_item foreign key (item_id) references catalog_items (id);
