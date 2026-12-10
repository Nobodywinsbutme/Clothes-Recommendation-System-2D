"""Build a portable collage bundle in experiments, then publish its separate assets and seed."""
from contextlib import contextmanager
from pathlib import Path
import shutil
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[2]
DATASET = ROOT / "data/all_outfits"
SEED = ROOT / "seed/all_outfits"
REPORTS = ROOT / "experiments/all_outfits"
BUILDS = ROOT / "experiments/dataset-builds"


@contextmanager
def outfit_build(*, append):
    BUILDS.mkdir(parents=True, exist_ok=True)
    lock = BUILDS / ".all_outfits.lock"
    lock.mkdir()
    try:
        with tempfile.TemporaryDirectory(dir=BUILDS) as tmp:
            work = Path(tmp)
            stage = work / "all_outfits"
            if append:
                shutil.copytree(DATASET, stage)
                shutil.copytree(SEED, stage / "seed")
                for name in ("items.jsonl", "outfits.jsonl"):
                    shutil.copy2(SEED / name, stage / name)
            else:
                if DATASET.exists() or SEED.exists():
                    raise FileExistsError("A catalog already exists in data/all_outfits or seed/all_outfits")
                stage.mkdir()
            yield stage
            # Keep portable relative image links inside the archive.
            archive = work / "all_outfits.zip"
            with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
                for path in sorted(stage.rglob("*")):
                    if path.is_file():
                        z.write(path, path.relative_to(work))
            gallery = stage / "gallery.html"
            gallery.write_text(local_gallery(gallery.read_text(encoding="utf-8")), encoding="utf-8")
            (stage / "README.md").write_text(
                "# All outfits\n\n[Gallery](gallery.html) · [Dataset and seed locations](../../data/README.md)\n",
                encoding="utf-8",
            )
            DATASET.mkdir(parents=True, exist_ok=True)
            REPORTS.mkdir(parents=True, exist_ok=True)
            SEED.parent.mkdir(parents=True, exist_ok=True)
            outputs = [(stage / n, DATASET / n) for n in ("source", "items", "items.csv")]
            outputs += [(stage / "seed", SEED), (gallery, REPORTS / gallery.name),
                        (stage / "README.md", REPORTS / "README.md"), (archive, REPORTS / archive.name)]
            backups, installed = [], []
            try:
                for index, (source, target) in enumerate(outputs):
                    if target.exists():
                        backup = work / f"previous-{index}"
                        target.rename(backup)
                        backups.append((backup, target))
                    source.rename(target)
                    installed.append((target, source))
            except BaseException:
                for target, source in reversed(installed):
                    target.rename(source)
                for backup, target in reversed(backups):
                    backup.rename(target)
                raise
    finally:
        lock.rmdir()


def local_gallery(html):
    for attr in ("src", "href"):
        for folder in ("items", "source"):
            html = html.replace(f'{attr}="{folder}/', f'{attr}="../../data/all_outfits/{folder}/')
    return html
