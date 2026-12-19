# Fashion Suggest

Fashion Suggest helps you put together an outfit from a photo catalog. Choose an occasion, a silhouette and a palette, then try a look. If the trousers work but the top feels wrong, keep the trousers and ask for another top. You can apply that change once or ask Studio to remember it for future suggestions.

Created by **Lê Đoàn Minh Ngọc**, **Phạm Trung Kiên**, **Nguyễn Hữu Hoàng Nam** and **Hoàng Minh Khôi**.

## Using Studio

1. Sign in and open **Create**. Choose a top with trousers, a top with a skirt, or a dress. Add preferences such as fit, color and pattern.
2. Review the garment photos. Refine one piece, keep an item you like, or reject a pairing while leaving both pieces available for other looks.
3. Save the result to your private wardrobe. Share a saved look to publish it in Discovery. Hearts on shared looks contribute to the community signal for each garment and for that exact combination.

## Project architecture

```text
Browser · Next.js / TypeScript                            localhost:3000
    │  answers, feedback, wardrobe actions · HTTP + JWT
    ▼
Backend · Spring Boot / Java 21                           localhost:8080
    ├── MySQL 8.4 · accounts, looks, hearts, impressions and refinements
    ├── Catalog · loads seed/all_outfits/items.jsonl into MySQL,
    │             serves data/all_outfits/items through /api/catalog/img/
    └── POST /outfits
          ▼
        AI service · FastAPI / PyTorch / CLIP              localhost:8000
          ├── Qdrant · retrieves garments by category and image embedding
          └── Catalog photos · checks each selected image is available
```

The frontend sends the questionnaire and any refinement to Spring Boot. The backend identifies the account, loads its confirmed preferences and calculates community popularity. The AI service finds candidate garments, scores them against the request, and ranks combinations by color, fit and feedback. Spring Boot saves the selected look in MySQL and returns its ID and photos to the browser. Flyway migrates the database before Hibernate validates the mapped entities.

| Location | Purpose |
|---|---|
| `frontend/` | Studio, Discovery, authentication and the wardrobe interface |
| `backend/` | REST endpoints, authentication, MySQL migrations and API integration tests |
| `ai-service/` | Recommendation engine, catalog builders, vector loader and model experiments |
| `seed/deepfashion/` | 20,000 catalog records and 512-dimensional image vectors for Studio |
| `seed/all_outfits/` | 418 garments grouped into 77 outfits for dataset experiments |
| `data/` | Local catalog photos, annotations and CSV files. Image paths must match the seed metadata. |
| `docs/project/`, `docs/research/` | Project records and research references |
| `experiments/` | Local previews and working notes, excluded from Git |

## Run the full project

These commands use PowerShell from the repository root. Install Docker Desktop with Linux containers and Docker Compose. For a fresh local Qdrant database, also have Python 3.14 available to run the seed loader. The first image build and the first CLIP model download need internet access.

**1. Configure the environment.** Create the local file once. If you already have a working database or Cloud connection, keep your existing file.

```powershell
if (!(Test-Path .env)) { Copy-Item .env.example .env }
```

Set `MYSQL_PASSWORD`, `MYSQL_ROOT_PASSWORD` and `JWT_SECRET` to three independently generated secrets. For a new installation, run the following locally three times and copy one result into each field. Keep `.env` private. See **Changing secrets on an existing installation** below if MySQL already has data.

```powershell
python -c "import secrets; print(secrets.token_hex(32))"
```

For **local Qdrant**, use these settings in `.env`. The AI container reaches Qdrant by its Compose service name. The loader running on your computer uses the published host port.

```dotenv
QDRANT_URL=http://qdrant:6333
QDRANT_API_KEY=
QDRANT_COLLECTION=fashion_items
```

For **Qdrant Cloud**, set `QDRANT_URL` to your cluster's HTTPS endpoint and `QDRANT_API_KEY` to its database API key. Use `fashion_items` for Studio. The 418-item collection uses a different label and image layout and has its own preview script.

**2. Prepare the photos.** Place the DeepFashion image tree under `data/img/`, preserving the paths recorded in `seed/deepfashion/items.jsonl`. A populated Qdrant collection supplies vectors and metadata. The app still needs the corresponding image files to select garments and display their photos. See the [dataset guide](data/README.md).

**3. Start the stack.**

```powershell
docker compose --profile full up -d --build
docker compose --profile full ps
```

**4. Load the catalog if your collection is empty.** For a new local database, run the following from the host. The loader uses NumPy and the Qdrant client; it does not re-embed the images.

```powershell
if (!(Test-Path ai-service/.venv/Scripts/python.exe)) { python -m venv ai-service/.venv }
& ./ai-service/.venv/Scripts/python.exe -m pip install numpy qdrant-client python-dotenv
& ./ai-service/.venv/Scripts/python.exe ai-service/scripts/load_qdrant.py --seed-dir seed/deepfashion --collection fashion_items
```

If you changed `QDRANT_HTTP_PORT`, pass the corresponding host URL with `--qdrant-url`. To populate a fresh Cloud collection, append `--cloud` to the loader command. An existing populated collection can be used immediately.

**5. Open Studio.** Visit [Fashion Suggest](http://localhost:3000), register or sign in, then create a look. The first suggestion can take longer while the AI service loads CLIP.

| Check | What it verifies |
|---|---|
| [Backend health](http://localhost:8080/api/health) | The Spring Boot HTTP service is running |
| [Backend to AI](http://localhost:8080/api/ping-ai) | Spring Boot can reach FastAPI |
| [AI to Qdrant](http://localhost:8000/health/qdrant) | The AI service can reach the configured vector database |

If suggestions fail, check the collection name, mounted photos and service logs. Stop the stack with `docker compose --profile full down`. The named volumes retain your databases.

```powershell
docker compose --profile full logs --tail 100 backend ai-service
```

## Deploy the AI service to Google Cloud Run

The full CLIP model needs more than 512 MB of RAM, so the AI service runs on Cloud Run instead of a small Render instance. The deployment keeps the 3.5 GB DeepFashion image tree out of the build context: it stages the FastAPI app plus the 418 `data/all_outfits/items` photos, bakes the CLIP weights into the image, and deploys with 4 GiB RAM, 2 vCPU and scale-to-zero.

```powershell
gcloud auth login
gcloud config set project atstore-e0f4e
./scripts/deploy-ai-service-cloudrun.ps1
```

The script builds `asia-southeast1-docker.pkg.dev/atstore-e0f4e/clothes-ai/ai-service` with Cloud Build and deploys the `clothes-ai-service` Cloud Run service. It reads `QDRANT_URL`, `QDRANT_API_KEY` and `QDRANT_COLLECTION` from the root `.env` and sets `CATALOG_IMAGE_DIR=/catalog/img`.

After the first deploy, copy the printed service URL into the Render backend environment variable `AI_SERVICE_URL` (for example `https://clothes-ai-service-xxxx-as.a.run.app`). The backend keeps its existing 60-second `AI_SUGGEST_TIMEOUT`; a cold start takes about 35 seconds because the weights are loaded from the image, not downloaded.

Use the log and health checks below to verify the new service:

```powershell
gcloud run services describe clothes-ai-service --region asia-southeast1 --format "value(status.url)"
curl "$env:AI_URL/health/qdrant"
```

## Automatic CI/CD

Pull requests and pushes to `main` run backend unit and integration tests, plus AI service and frontend unit tests:

| Job | Command |
|---|---|
| `Backend unit tests` | `./mvnw -B --no-transfer-progress test -Dgroups=unit` in `backend/` |
| `Backend integration tests` | `./mvnw -B --no-transfer-progress test -DexcludedGroups=unit` in `backend/`; starts MySQL 8.4 with Testcontainers |
| `AI service unit tests` | `python -m unittest discover -s tests -p "test_*.py" -v` in `ai-service/`, after installing CPU torch and `requirements.txt` |
| `Frontend unit tests` | `npm ci` then `npm test` in `frontend/` |

Pull requests only run the tests. A push to `main` runs them again and, when all four test jobs pass, the `Deploy AI service (Cloud Run)` job builds and deploys the AI image. The integration job uses the Docker daemon on the Ubuntu runner for Testcontainers; it does not need a separate database service or production credentials. The image is tagged with the commit SHA; Cloud Run's existing environment variables (Qdrant credentials, `CATALOG_IMAGE_DIR`, `DEVICE`) are kept. Authentication uses Workload Identity Federation (pool `github-actions`, service account `github-deploy@atstore-e0f4e.iam.gserviceaccount.com`), so no service-account key or GitHub secret is stored in the repository.

Render deploys `backend` and `frontend` automatically from `main`; the AI service is updated only by the workflow (or by the manual script above). To stop merges while tests fail, protect `main` in GitHub and require the four test jobs as status checks.

## Changing secrets on an existing installation

Edit the root `.env` on your own machine. Use a password manager to keep the new values. The browser only needs the public backend URL.

**JWT signing key.** Generate a fresh value with at least 32 bytes of entropy using the command above. Replace `JWT_SECRET` in `.env`, then recreate the backend. Existing tokens become invalid and users sign in again.

```powershell
docker compose --profile full up -d --force-recreate backend
```

**MySQL application and root passwords.** These variables initialize accounts when MySQL creates its data directory. For an existing volume, first back up the database. Open the MySQL client and enter the **current** root password when prompted. The command disables client-side SQL history for this session.

```powershell
docker compose exec -e MYSQL_HISTFILE=/dev/null mysql mysql -u root -p
```

Inside MySQL, check the real account names and hosts before running `ALTER USER`. The example assumes the default application account `fashion`@`%`. Replace the example values privately with two different generated passwords. Apply the root change to the intended root account entries returned by the query.

```sql
SELECT User, Host FROM mysql.user WHERE User IN ('fashion', 'root');
ALTER USER 'fashion'@'%' IDENTIFIED BY '<new-application-password>';
ALTER USER 'root'@'localhost' IDENTIFIED BY '<new-root-password>';
```

Keep that session open while you verify the new credentials in a second session. Update `MYSQL_PASSWORD` and `MYSQL_ROOT_PASSWORD` in `.env` to match. Recreate MySQL and the backend with the existing volume, then sign in and open your wardrobe to verify the connection.

```powershell
docker compose --profile full up -d --force-recreate mysql backend
```

**Qdrant Cloud API key.** Create a replacement database key for the same cluster, update `QDRANT_API_KEY` in `.env`, and recreate the AI service. Check AI-to-Qdrant health and request one suggestion before revoking the old key. The runtime needs catalog read access; the seed loader also needs write access when importing data.

```powershell
docker compose --profile full up -d --force-recreate ai-service
```

## Upgrading an older MySQL database

Fresh databases run the Flyway migrations in order: V1 accounts and history, V2 the original Studio tables, V3 catalog items, V4 looks, V5 text item ids, V6 hearts and impressions. Databases already managed by Flyway receive the missing versions on startup. For a populated database predating Flyway, back it up and rehearse the upgrade on a copy. Compare the existing table definitions, unique keys, foreign keys and indexes with the [migration scripts](backend/src/main/resources/db/migration/), including the history index on `(user_id, created_at)`. Reconcile differences before performing a one-time baseline at version 1. For a verified copy, the Spring Boot option is `--spring.flyway.baseline-on-migrate=true`. Confirm the migration history and the counts of accounts, looks and hearts, then return to the default startup configuration.
