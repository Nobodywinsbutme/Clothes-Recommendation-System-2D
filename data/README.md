# Dataset quần áo của dự án

Bản đầy đủ đang dùng để quản lý là `data/all_outfits/`: **77 outfit, 418 item**.
Có 30 outfit từ Pinterest Complete The Look, 19 collage người dùng gửi ban đầu,
19 collage trong đợt kế tiếp và 9 collage trong đợt mới nhất. Ảnh áo cam đã có
và ảnh chấm bi gửi hai lần được nhận diện để không thêm trùng.

- `all_outfits/source/`: ảnh collage gốc để đối chiếu; một số outfit Pinterest
  có thể cùng dùng chung một ảnh nguồn.
- `all_outfits/items/`: 418 ảnh từng món, gồm JPG của bộ Pinterest cũ và PNG
  nền trong suốt của các collage người dùng gửi. Một đôi giày hoặc bông tai
  được tính là một item.
- `all_outfits/items.csv` và `all_outfits/items.jsonl`: cùng một danh mục gồm
  `id` số, `item_code`/tên ảnh, loại, `category_type`, màu, phong cách,
  `outfit_id`, đường dẫn ảnh, nguồn và `review_note`.
- `all_outfits/outfits.jsonl`: các `item_ids` thuộc cùng một outfit.
- `all_outfits/seed/items.jsonl`, `seed/outfits.jsonl`, `seed/vectors.npy`:
  dữ liệu cùng thứ tự với 418 vector 512 chiều, model ViT-B-32/openai. `id`
  và `category_type` phù hợp với `load_qdrant.py` của nhánh Kiên.
- `all_outfits/gallery.html`: xem ảnh gốc và từng món cùng lúc.
- `all_outfits.zip`: bản đầy đủ được Git theo dõi để Kiên nhận qua GitHub.

```bash
open data/all_outfits/gallery.html
```

Để Kiên nhận bộ này qua GitHub, commit cả `data/all_outfits.zip` và các script,
README trên nhánh Ngọc, push lên origin, rồi **merge nhánh Ngọc vào nhánh Kiên**.
Chỉ `git pull` trên nhánh Kiên không tự lấy commit thuộc nhánh Ngọc. Sau khi
merge và pull về máy Kiên, giải nén bản đầy đủ (nên sao lưu thư mục cũ nếu cần):

```bash
cd /duong/dan/Clothes-Recommendation-System-2D
mv data/all_outfits data/all_outfits_backup  # chỉ chạy nếu thư mục cũ tồn tại
ditto -x -k data/all_outfits.zip data
```

Nhánh Kiên có `ai-service/scripts/load_qdrant.py`; khi Qdrant đang chạy, lệnh
sau thay collection `fashion_items` bằng 418 món của bộ này:

```bash
python3 ai-service/scripts/load_qdrant.py \
  --seed-dir data/all_outfits/seed --collection fashion_items --recreate
```

`--recreate` xóa collection `fashion_items` cũ trước khi nạp. Nếu muốn kiểm tra
riêng trước khi thay collection đang dùng, bỏ `--recreate` và đổi
`--collection all_outfits`.

Trong hai đợt ảnh mới, collage trùng và phụ kiện không phù hợp đã được loại khỏi
danh mục. Thư mục `data/all_outfits/` bị Git ignore; file ZIP là bản dùng để
chia sẻ qua GitHub. Mọi chỉnh sửa dataset cần đóng gói lại ZIP trước khi commit.
Ảnh Pinterest cũ không có nhãn phong cách nên `style` là `unknown`; màu và phong
cách của collage người dùng gửi được gắn thủ công. Duyệt `gallery.html` và các
`review_note` trước khi dùng dữ liệu cho huấn luyện.

Script `ai-service/scripts/append_user_collages.py` lưu cách cắt và nhãn của 19
collage mới. Nó có thể cắt lại batch này từ các ảnh gốc đã lưu bằng lệnh:

```bash
PYTHONPATH=data/.python-deps python3 ai-service/scripts/append_user_collages.py --refresh
```

Script `ai-service/scripts/append_more_collages.py` lưu vùng cắt và nhãn của 9
collage ở đợt mới nhất. Các ảnh gốc đã có trong `all_outfits/source/`; để
chạy lại từ đầu phải lấy lại các file đầu vào có tên ghi trong script.

`data/raw/` giữ repo Pinterest Complete The Look ban đầu để đối chiếu hoặc tự tạo
lại bộ khác; bộ gộp `all_outfits/` không cần thư mục đó khi sử dụng.
