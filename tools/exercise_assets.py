"""Build or validate the offline exercise catalog and make its review contact sheet.

Run python tools/exercise_assets.py to validate the bundled images.
For illustration revisions, pass --sheets with the generated source sheet paths.
"""
import argparse
import hashlib
import json
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
CATALOG = ASSETS / "data/catalog.json"

PLANS = [
    (1, "Legs A", "Quadriceps, calves and abs",
     "squat:3:8:10 leg_press:3:10:12 leg_extension:3:12:15 seated_curl:3:12 standing_calf:3:15:20 crunch:3:15 plank:2:30:45"),
    (2, "Push A", "Chest, shoulders and triceps",
     "bench:3:8:10 incline_db:3:10:12 cable_fly:2:12:15 shoulder_press:2:10:12 db_lateral:3:15 rope_push:3:12 overhead_triceps:2:12"),
    (3, "Pull A", "Back, biceps and forearms",
     "lat_wide:3:12 cable_row:3:12 db_row:3:10 face_pull:3:15 ez_curl:3:12 hammer:2:12 wrist_curl:2:15"),
    (4, "Legs B", "Hamstrings, glutes, lower back and abs",
     "rdl:3:8:10 split_squat:3:10 hip_thrust:3:12 lying_curl:2:12 seated_calf:3:20 back_extension:2:12 knee_raise:3:12 bird_dog:2:10"),
    (5, "Push B", "Upper chest, shoulders and triceps",
     "incline_bench:3:10 machine_press:3:12 pec_deck:2:15 shoulder_press:3:10 cable_lateral:3:15 assisted_dips:2:10 cable_push:2:12"),
    (6, "Pull B", "Back, traps, biceps and forearms",
     "lat_neutral:3:12 tbar:3:10 straight_arm:2:12 reverse_pec:3:15 shrug:3:12 preacher:3:12 reverse_curl:2:15 farmer:2:30"),
    (7, "Active recovery", "Walking, posture and mobility",
     "walking:1:1200:1800 chin_tuck:2:10 wall_angel:2:10 cat_cow:2:10 bridge:2:15 bird_dog:2:10 hip_flexor:1:30"),
]
MOBILITY = "chin_tuck:1:10 blade_squeeze:1:10 wall_angel:1:10 doorway:1:20 hip_flexor:1:20 bird_dog:1:6 cat_cow:1:8 bridge:1:10 walking_break:1:120"

CUTS = {
    "legs": [0, .265, .533, .763, 1],
    "push": [0, .256, .518, .754, 1],
    "pull": [0, .276, .520, .746, 1],
    "mobility": [0, .25, .473, .748, 1],
    "accessory": [0, .254, .498, .751, 1],
    "recovery": [0, .254, .514, .786, 1],
    "corrections": [0, .319, .681, 1],
    "fix2": [0, .355, .673, 1],
    "states": [0, .534, 1],
}


def prescription(spec):
    identifier, sets, low, *high = spec.split(":")
    return {"exerciseId": identifier, "sets": int(sets), "low": int(low), "high": int(high[0] if high else low)}


def export_catalog():
    exercises = []
    for line in (ROOT / "tools/exercises.tsv").read_text(encoding="utf-8-sig").splitlines():
        if not line or line.startswith("#"):
            continue
        identifier, name, primary, secondary, equipment, difficulty, kind, rest, unit, start, end, breathing, form, mistake, safety = line.split("|")
        guide = [("Setup", start), ("Movement", end)]
        gait = {
            "walking": ("Heel contact", "Mid-stance"),
            "walking_break": ("Begin walking", "Transfer your weight"),
            "treadmill_warm_up": ("Start at low speed", "Settle into your stride"),
            "treadmill_cool_down": ("Begin the cooldown", "Continue at an easy pace"),
            "cat_cow": ("Cow position", "Cat position"),
            "squat": ("Standing position", "Bottom position"),
            "plank": ("Forearm setup", "Hold the plank"),
            "rdl": ("Setup", "Hip hinge"),
        }
        if identifier in gait:
            guide = list(zip(gait[identifier], (start, end)))
        if identifier == "rdl":
            guide.append(("Return upright", "Drive your hips forward to stand tall. Keep the bar close and finish with hips stacked over your feet."))
        steps = [
            {"number": i, "asset": f"exercises/{identifier}/step_{i:02}.webp", "title": title,
             "instruction": instruction, "description": f"{name}, {title.lower()}. {instruction}"}
            for i, (title, instruction) in enumerate(guide, 1)
        ]
        exercises.append(dict(id=identifier, name=name, primary=primary.split(","), secondary=secondary.split(","),
                              equipment=equipment, difficulty=difficulty, type=kind, rest=int(rest),
                              unit=unit, breathing=breathing, form=form, mistake=mistake, safety=safety, steps=steps))
    catalog = {
        "exercises": exercises,
        "plans": [dict(day=day, title=title, muscles=muscles, exercises=[prescription(s) for s in values.split()])
                  for day, title, muscles, values in PLANS],
        "mobility": [prescription(s) for s in MOBILITY.split()],
    }
    CATALOG.write_text(json.dumps(catalog, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return catalog


def build_illustrations(files):
    def source(key):
        return Image.open(files[key]["file"]).convert("RGB")

    def tiles(key, ids):
        sheet = source(key)
        width, height = sheet.size
        y = CUTS.get(key, [i / len(ids) for i in range(len(ids) + 1)])
        for row, identifier in enumerate(ids):
            if identifier is None:
                continue
            for col in range(2):
                image = sheet.crop((round(width * col / 2) + 5, round(height * y[row]) + 5,
                                    round(width * (col + 1) / 2) - 5, round(height * y[row + 1]) - 5))
                save(image, f"exercises/{identifier}/step_{col + 1:02}.webp")

    def save(image, relative):
        path = ASSETS / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        image.thumbnail((820, 740), Image.Resampling.LANCZOS)
        image.save(path, "WEBP", quality=91, method=6)

    for key, sheet in files.items():
        if "ids" in sheet:
            tiles(key, sheet["ids"])
    tiles("corrections", ["hip_thrust", "face_pull", "cable_push"])
    tiles("fix2", ["overhead_triceps", "back_extension", "hip_flexor"])
    tiles("gait", ["walking", None, None, "walking_break"])
    if "treadmill" in files:
        tiles("treadmill", ["treadmill_warm_up", "treadmill_cool_down"])
    save(source("rdlFinish"), "exercises/rdl/step_03.webp")
    anatomy = source("anatomy")
    w, h = anatomy.size
    save(anatomy.crop((4, 4, (w // 2) - 4, h - 4)), "anatomy/front.webp")
    save(anatomy.crop(((w // 2) + 4, 4, w - 4, h - 4)), "anatomy/rear.webp")
    states = source("states")
    w, h = states.size
    split = round(h * CUTS["states"][1])
    save(states.crop((4, 4, w - 4, split - 4)), "branding/completion.webp")
    save(states.crop((4, split + 4, w - 4, h - 4)), "branding/empty.webp")


def validate(catalog):
    ids = {exercise["id"] for exercise in catalog["exercises"]}
    assert len(ids) == len(catalog["exercises"]), "Duplicate exercise ID"
    assert [plan["day"] for plan in catalog["plans"]] == list(range(1, 8)), "Invalid week"
    used = {entry["exerciseId"] for plan in catalog["plans"] for entry in plan["exercises"]}
    used.update(entry["exerciseId"] for entry in catalog["mobility"])
    used.update(("treadmill_warm_up", "treadmill_cool_down"))
    assert used == ids, f"Unreferenced or missing exercises {used ^ ids}"
    count = 0
    assets = set()
    for exercise in catalog["exercises"]:
        steps = exercise["steps"]
        assert len(steps) >= 2, exercise["name"]
        assert [step["number"] for step in steps] == list(range(1, len(steps) + 1))
        seen = set()
        for step in steps:
            asset = step["asset"]
            assert asset.startswith(f'exercises/{exercise["id"]}/') and ".." not in asset
            assert asset not in assets and all(step[key].strip() for key in ("title", "instruction", "description"))
            assets.add(asset)
            path = ASSETS / asset
            assert path.is_file() and path.stat().st_size > 0 and path.is_relative_to(ASSETS)
            with Image.open(path) as figure:
                figure.verify()
            with Image.open(path) as figure:
                assert figure.format == "WEBP" and min(figure.size) >= 220, asset
                pixels = figure.convert("RGB")
                assert any(high - low > 35 for low, high in pixels.getextrema()), asset
                digest = hashlib.sha256(pixels.tobytes()).digest()
                assert digest not in seen, asset
                seen.add(digest)
            count += 1
    actual = {p.relative_to(ASSETS).as_posix() for p in (ASSETS / "exercises").rglob("*.webp")}
    assert assets == actual, f"Unexpected or missing step files {assets ^ actual}"
    print(f"Validated {len(ids)} exercises, {count} distinct instructional images, and 7 days.")


def contact_sheet(catalog, target):
    columns, card_w, card_h = 4, 410, 145
    rows = (len(catalog["exercises"]) + columns - 1) // columns
    canvas = Image.new("RGB", (columns * card_w, rows * card_h + 58), "#15191E")
    draw = ImageDraw.Draw(canvas)
    heading = ImageFont.load_default(size=24)
    body = ImageFont.load_default(size=14)
    draw.text((12, 12), "RepForge  /  Exercise guide contact sheet", font=heading, fill="#B8F34A")
    for i, exercise in enumerate(catalog["exercises"]):
        x, y = (i % columns) * card_w + 7, (i // columns) * card_h + 55
        draw.text((x, y), exercise["name"], font=body, fill="white")
        cell = (card_w - 15) // len(exercise["steps"])
        for j, step in enumerate(exercise["steps"]):
            with Image.open(ASSETS / step["asset"]) as source:
                image = source.convert("RGB")
                image.thumbnail((cell - 6, 102), Image.Resampling.LANCZOS)
                canvas.paste(image, (x + j * cell + (cell - image.width) // 2, y + 23))
                draw.text((x + j * cell + 6, y + 124), step["title"], font=body, fill="#BBC4BE")
    target.parent.mkdir(parents=True, exist_ok=True)
    canvas.save(target)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sheets", type=Path)
    parser.add_argument("--catalog", action="store_true")
    parser.add_argument("--contact", type=Path)
    args = parser.parse_args()
    if args.sheets:
        build_illustrations(json.loads(args.sheets.read_text(encoding="utf-8-sig")))
    catalog = export_catalog() if args.catalog or args.sheets else json.loads(CATALOG.read_text(encoding="utf-8"))
    validate(catalog)
    if args.contact:
        contact_sheet(catalog, args.contact)

