"""Build the attributed nationwide snapshot from the pinned public SGIS derivative."""
import gzip
import hashlib
import json
from pathlib import Path
import sys

import shapely as geo

SHA = "843ece3a0b3429742cd4a1b699cc13987a88b5e5401f382e7fdaaa194ea5e605"
OUTPUT = Path(__file__).resolve().parents[2] / "src/main/resources/regions/20261001.tsv.gz"


def load(source):
    raw = Path(source).read_bytes()
    if hashlib.sha256(raw).hexdigest() != SHA:
        raise ValueError("Unexpected snapshot checksum")
    features = json.loads(raw)["features"]
    records = {}
    for feature in features:
        attrs = feature["properties"]
        code = attrs["adm_cd2"]
        prefix = attrs["sidonm"] + " " + attrs["sggnm"] + " "
        if (not code.isdigit() or len(code) != 10 or code in records or not code.startswith(attrs["sgg"])
                or not code.startswith(attrs["sido"]) or not attrs["adm_nm"].startswith(prefix)):
            raise ValueError(code)
        polygon = geo.from_geojson(json.dumps(feature["geometry"]))
        if polygon.geom_type == "Polygon":
            polygon = geo.MultiPolygon([polygon])
        if polygon.is_empty or not polygon.is_valid or polygon.geom_type != "MultiPolygon":
            raise ValueError(code)
        records[code] = (attrs, polygon)
    return dict(sorted(records.items()))


def build(source):
    records = load(source)
    codes = list(records)
    polygons = [row[1] for row in records.values()]
    tree = geo.STRtree(polygons)
    pairs = []
    for i, shape in enumerate(polygons):
        for j in sorted(tree.query(shape)):
            if i < j and geo.relate_pattern(shape, polygons[j], "F***1****"):
                pairs.append((codes[i], codes[j]))
    rows = []
    for length, level, key in [(2, "SIDO", "sidonm"), (5, "SIGUNGU", "sggnm"), (10, "EUPMYEONDONG", "adm_nm")]:
        areas = {}
        for code, (attrs, shape) in records.items():
            name = attrs[key].split()[-1] if length == 10 else attrs[key]
            area = code[:length]
            label, parts = areas.setdefault(area, (name, []))
            if label != name:
                raise ValueError(area)
            parts.append(shape)
        for code, (name, parts) in areas.items():
            geom = parts[0] if len(parts) == 1 else geo.union_all(parts)
            if geom.is_empty or not geom.is_valid:
                raise ValueError(code)
            center = geom.representative_point()
            if not any(part.contains(center) for part in parts):
                center = max(parts, key=lambda part: part.area).representative_point()
            # Leaf polygons are used for point lookup. Generalize only the parent outlines.
            if length < 10:
                geom = geom.simplify(0.00025 if length == 5 else 0.001, preserve_topology=True)
            parent = code[:5] if length == 10 else code[:2] if length == 5 else ""
            rows.append([code, name, parent, level, center.x, center.y, *geom.bounds, geo.to_geojson(geom)])
        print(level, len(areas), flush=True)
    print("adjacencies", len(pairs), flush=True)
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    with gzip.GzipFile(filename="", mode="wb", fileobj=OUTPUT.open("wb"), mtime=0, compresslevel=9) as out:
        for row in rows + pairs:
            out.write(("\t".join(map(str, row))+"\n").encode())
    print(OUTPUT.stat().st_size, hashlib.sha256(OUTPUT.read_bytes()).hexdigest())


if __name__ == "__main__":
    build(sys.argv[1])
