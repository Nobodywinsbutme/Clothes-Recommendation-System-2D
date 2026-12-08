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

Git theo dõi trực tiếp thư mục `data/all_outfits/`. Sau khi clone hoặc pull,
mở `data/all_outfits/gallery.html` để xem ảnh. Khi cập nhật dataset, commit
các file thay đổi trong thư mục này. ZIP do các script tạo chỉ là bản xuất cục bộ.

### Nạp lên Qdrant Cloud

Điền endpoint HTTPS của cluster vào `QDRANT_URL` và API key có quyền ghi vào
`QDRANT_API_KEY` trong file `.env` ở gốc repo. Chạy từ gốc repo trong môi
trường Python có `numpy`, `qdrant-client` và `python-dotenv`:

```powershell
python ai-service/scripts/load_qdrant.py --cloud --seed-dir data/all_outfits/seed --collection all_outfits
```

Lệnh tạo collection nếu cần rồi upsert theo ID. Khi nạp lại vào cùng collection,
các ID trùng sẽ được cập nhật. Trong Qdrant Cloud Dashboard, mở Collections →
`all_outfits` để xem 418 điểm. Mỗi điểm gồm vector và metadata với đường dẫn ảnh
tương đối; file ảnh nằm trong repo. Để chạy trên Qdrant cục bộ tại cổng 6333,
bỏ tùy chọn `--cloud`.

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
