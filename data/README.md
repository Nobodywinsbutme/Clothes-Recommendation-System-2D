# Fashion Suggest datasets

The repository includes two catalog seeds with the metadata and image vectors needed to populate Qdrant. To display garments in Studio or rebuild a seed, you also need the corresponding photos on your machine. Git tracks this guide in `data/` and ignores the local images, source annotations and CSV files.

## Directory layout

| Path from the repository root | Contents |
|---|---|
| `data/img/` | DeepFashion photos used by the AI service and backend. Preserve the `img/<folder>/<photo>.jpg` paths recorded in the catalog. |
| `data/Category and Attribute Prediction Benchmark/Anno_coarse/` | Category, attribute and bounding-box annotations for rebuilding the DeepFashion seed. |
| `data/all_outfits/source/` | 77 original outfit collages. |
| `data/all_outfits/items/` | 418 individual garment and accessory photos. The seed's `image` paths are relative to `data/`. |
| `data/all_outfits/items.csv` | A catalog for looking up an item ID, its outfit and its photo. |
| `seed/deepfashion/` | 20,000 records in `items.jsonl`, their embeddings in `vectors.npy` and dataset metadata in `meta.json`. |
| `seed/all_outfits/` | 418 records in `items.jsonl`, 77 groups in `outfits.jsonl`, their embeddings in `vectors.npy` and dataset metadata in `meta.json`. |
| `experiments/` | Local galleries, recommendation previews and working notes. Rebuild scripts use `experiments/dataset-builds/` for intermediate files. |

## Prepare the photos

For the main Studio catalog, copy the team's DeepFashion image tree into `data/img/`. For the separate 77-outfit dataset, you can recover the photos and CSV from project history. On a fresh checkout, run this command from the repository root:

```powershell
git restore --source=b8ff1c9 --worktree -- data/all_outfits/items data/all_outfits/source data/all_outfits/items.csv
```

This restores the files to your working tree. They remain ignored by Git. If you have edited these files locally, back them up before running the command or updating an older checkout where Git still tracks them.

## Load a seed into Qdrant

Run the command for the catalog you want from the repository root, using the AI service's Python environment. Each line of item metadata corresponds to the same row in the 512-dimensional vector matrix. Use a separate collection for each catalog.

```powershell
python ai-service/scripts/load_qdrant.py --seed-dir seed/deepfashion --collection fashion_items
python ai-service/scripts/load_qdrant.py --seed-dir seed/all_outfits --collection all_outfits
```

For Qdrant Cloud, add `--cloud` and set `QDRANT_URL` and `QDRANT_API_KEY` in your private `.env`. The loader inserts or updates points by item ID.

Studio uses DeepFashion's category labels and photo paths. To preview recommendations from the 418-item catalog, run the test that maps its labels and paths, then open `experiments/all_outfits_preview.html`.

```powershell
python ai-service/tests/preview_all_outfits.py
```

## Rebuild the datasets

**DeepFashion.** Check the annotations and photo paths from the repository root with `python ai-service/scripts/build_dataset.py --dry-run --limit 2000`. A full embedding run writes its output to `seed/deepfashion/` by default.

**Outfit collages.** If you already have the seed and photos, you can use them directly. To reproduce the original batches, run the following scripts from `ai-service/scripts/`, or use their full relative paths from the repository root.

1. Run `build_pinterest_dataset.py --embed` with the source file at `data/raw/pinterest-complete-the-look/datasets/raw_test.tsv`. Run `build_user_outfits.py --embed` with the 19 original photos named `-2.webp` through `-20.webp` under `data/user_outfits/source/`. Both scripts write intermediate files to `experiments/dataset-builds/`.
2. Run `merge_outfit_datasets.py` with empty output locations to create the initial 49-outfit catalog.
3. Run `append_user_collages.py` and then `append_more_collages.py`, passing the corresponding batch of source photos with `--input-dir`.

Each completed batch places photos and the CSV in `data/all_outfits/`, the seed in `seed/all_outfits/`, and the gallery and ZIP archive in `experiments/all_outfits/`. The archive preserves the relative photo paths so the gallery also works after extraction.
