# Dữ liệu cho Fashion Suggest

Git theo dõi hướng dẫn này và hai bộ seed trong thư mục `seed/` ở gốc repo. Ảnh, nhãn nguồn và CSV trong `data/` nằm trên máy của từng thành viên. Khi clone mới, có thể nạp Qdrant ngay từ seed. Để Studio hiển thị ảnh và để script xử lý ảnh chạy được, cần chuẩn bị thêm các file bên dưới.

| Vị trí từ gốc repo | Nội dung |
|---|---|
| `data/img/` | Ảnh DeepFashion. Giữ nguyên đường dẫn `img/<thư mục>/<ảnh>.jpg` trong metadata. AI service và backend cùng đọc cây ảnh này. |
| `data/Category and Attribute Prediction Benchmark/Anno_coarse/` | Nhãn category, attribute và bounding box để tạo lại seed DeepFashion. |
| `data/all_outfits/source/` | 77 ảnh collage nguồn. |
| `data/all_outfits/items/` | 418 ảnh từng món. Các giá trị `image` trong seed được tính tương đối từ `data/`. |
| `data/all_outfits/items.csv` | Danh mục để đọc, đối chiếu ID món với outfit và ảnh. |
| `seed/deepfashion/` | 20.000 dòng `items.jsonl`, ma trận `vectors.npy` và `meta.json`. |
| `seed/all_outfits/` | 418 dòng `items.jsonl`, 77 nhóm trong `outfits.jsonl`, `vectors.npy` và `meta.json`. |
| `experiments/` | Gallery, báo cáo thử gợi ý và tài liệu cá nhân. Các batch tạo lại dùng `experiments/dataset-builds/` làm thư mục trung gian. |

## Chuẩn bị ảnh

Chép DeepFashion từ bộ dữ liệu nhóm đang dùng. Đối với bộ 77 outfit, có thể lấy riêng ảnh và CSV từ commit của nhóm trên **checkout mới** bằng lệnh dưới đây. Chạy ở gốc repo khi chưa có bản dữ liệu cục bộ cần giữ:

```powershell
git restore --source=b8ff1c9 --worktree -- data/all_outfits/items data/all_outfits/source data/all_outfits/items.csv
```

Lệnh chỉ đưa các file về working tree; quy tắc Git ignore vẫn áp dụng. Thành viên có thay đổi local trong các thư mục này nên sao lưu trước khi cập nhật nhánh, vì Git từng theo dõi các file ảnh.

## Nạp seed vào Qdrant

Chạy từ gốc repo trong môi trường Python của AI service. Mỗi dòng metadata khớp với một hàng vector 512 chiều theo cùng thứ tự. Chọn đúng collection để hai catalog độc lập:

```powershell
python ai-service/scripts/load_qdrant.py --seed-dir seed/deepfashion --collection fashion_items
python ai-service/scripts/load_qdrant.py --seed-dir seed/all_outfits --collection all_outfits
```

Muốn nạp lên Cloud, thêm `--cloud` và đặt `QDRANT_URL`, `QDRANT_API_KEY` trong `.env` riêng. Loader upsert theo ID. Studio hiện dùng quy ước nhãn và đường dẫn của DeepFashion. Bài test với 418 món có bước ánh xạ riêng:

```powershell
python ai-service/tests/preview_all_outfits.py
```

Mở `experiments/all_outfits_preview.html` để xem kết quả.

## Tạo lại dữ liệu

- **DeepFashion.** Kiểm tra nhãn và ảnh bằng `python ai-service/scripts/build_dataset.py --dry-run --limit 2000`. Khi chạy tạo vector, đầu ra mặc định là `seed/deepfashion/`.
- **Bộ outfit.** Nếu đã có seed và ảnh, có thể dùng trực tiếp. Để tái tạo các batch lịch sử, `build_pinterest_dataset.py --embed` đọc `data/raw/pinterest-complete-the-look/datasets/raw_test.tsv`; `build_user_outfits.py --embed` cần 19 ảnh gốc `data/user_outfits/source/-2.webp` đến `-20.webp`. Hai script tạo sản phẩm trung gian trong `experiments/dataset-builds/`. Chạy các script này từ `ai-service/scripts/` hoặc chỉ rõ đường dẫn script từ gốc repo.
- `merge_outfit_datasets.py` tạo bản đầu 49 outfit trên một cây đầu ra trống. Hai script `append_user_collages.py` và `append_more_collages.py` nhận ảnh các đợt sau qua `--input-dir`. Khi một batch hoàn tất, ảnh và CSV đi vào `data/all_outfits/`, seed vào `seed/all_outfits/`, gallery và ZIP vào `experiments/all_outfits/`. ZIP giữ cấu trúc portable để mở sau khi giải nén.
