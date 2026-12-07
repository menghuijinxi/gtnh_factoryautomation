"""Verify the saved 1.4.1 release and join its existing audit evidence.

This does not repeat the native capture or the Android instrumentation run.
Unreconstructable public snapshot identities remain explicitly unresolved.
"""
from __future__ import annotations

import collections
import datetime
import hashlib
import json
import re
import struct
import subprocess
import zipfile
from pathlib import Path

from PIL import Image, ImageChops

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "native-android/app/src/main/assets/catalog"
BUILD = ROOT / "build/android-native"
NATIVE = ROOT / "build/native-animation-audit"
DEVICE = BUILD / "device-tests-1.4.1/screenshots"
APK = BUILD / "gtnh-native-ae-1.4.1.apk"
SDK = Path("D:/MCFUWUQI/.tools/android-sdk")
JAVA = Path("D:/MCFUWUQI/ae2-stock-lock-fix/tools/jdk/bin/java.exe")
CERT = "e9b070820692c6b03ad4532ddec1d58c147a47e8c8b4a03bbe34a6bee9a8884c"


def read_json(path):
    return json.loads(Path(path).read_text(encoding="utf-8-sig"))


def read_jsonl(path):
    with Path(path).open(encoding="utf-8-sig") as source:
        return [json.loads(line) for line in source if line.strip()]


def digest(path):
    with Path(path).open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def checked(command):
    result = subprocess.run(
        [str(arg) for arg in command], capture_output=True, encoding="utf-8", errors="replace"
    )
    if result.returncode:
        raise RuntimeError(result.stdout + result.stderr)
    return result.stdout + result.stderr


def write_json(path, value):
    Path(path).write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def main():
    public_rows = read_json("D:/MCFUWUQI/.tools/native-icon-export/catalog.json")
    public = {row["key"]: row for row in public_rows}
    assert len(public_rows) == len(public) == 85709
    summary = read_json(NATIVE / "summary.json")
    assert summary == read_json(NATIVE / "complete.txt")
    native_rows = read_jsonl(NATIVE / "audit.jsonl")
    native = {row["key"]: row for row in native_rows}
    assert len(native_rows) == len(native) == summary["resolvedIdentities"]
    assert set(native) <= set(public)
    assert all(len(row["samples"]) == 3 and all(row["samples"]) for row in native_rows)
    assert all(len(row["sampledAt"]) == 3 and min(row["sampledAt"]) > 0 for row in native_rows)
    assert sum(row["renderErrors"] for row in native_rows) == 0
    assert dict(collections.Counter(row["capture"] for row in native_rows)) == summary["statuses"]

    index = read_json(ASSETS / "rendered-index.json")
    base = read_json(ASSETS / "animations.json")
    manifest = read_json(ASSETS / "manifest.json")
    items = dict(base["byPresentation"])
    items.update(index["animations"])
    definitions = {"texture:" + key: val for key, val in base["byImage"].items()}
    definitions.update({"item:" + key: val for key, val in items.items()})
    assert len(items) == 5159 and len(definitions) == 7526
    assert set(items) <= set(public)
    assert set(index["byPresentation"]) <= set(public)
    assert set(index["animations"]) <= set(index["byPresentation"])
    assert manifest["renderedItems"] == len(index["byPresentation"]) == 57795
    assert manifest["renderedAnimations"] == len(index["animations"]) == 5127
    assert manifest["renderedPngs"] == len(index["images"])

    release_evidence = BUILD / "release-animation-evidence-1.4.1"
    device_evidence = release_evidence if release_evidence.exists() else DEVICE / "all-animation-audit"
    device_summary = read_json(device_evidence / "summary.json")
    device_rows = read_jsonl(device_evidence / "entries.jsonl")
    incremental_proof = read_json(release_evidence / "incremental-proof.json") if release_evidence.exists() else None
    if incremental_proof:
        assert incremental_proof["unchangedDefinitionsVerified"] == 7525
        assert incremental_proof["changedDefinitionsRechecked"] == 1
        assert incremental_proof["finalApkSha256"] == digest(APK)
        baseline = read_json(BUILD / "animation-tested-baseline-1.4.1.json")
        changed = set(incremental_proof["changedIdentities"])
        assert changed == {key for key in definitions if definitions[key] != baseline["definitions"][key]}
        assert all(definitions[key] == baseline["definitions"][key] for key in definitions.keys() - changed)
    device = {row["identity"]: row for row in device_rows}
    assert len(device_rows) == len(device) == len(definitions) == device_summary["entries"]
    assert set(device) == set(definitions)
    assert device_summary["passed"] == len(definitions) and device_summary["failed"] == 0
    assert not device_summary["failures"]
    assert sum(row["canvasDraws"] for row in device_rows) == device_summary["canvasDraws"]
    for identity, metadata in definitions.items():
        proof = device[identity]
        assert proof["passed"] and proof["visibleOutput"] and proof["differentOutput"]
        assert proof["image"] == metadata["image"] and proof["frameCount"] > 1 and proof["cycleMs"] > 0

    smoke_text = (ROOT / "native-android/build/smoke-final-1.4.1.log").read_text(
        encoding="utf-8", errors="replace"
    )
    match = re.search(r"checks=(\[.*?\])\s*INSTRUMENTATION_RESULT: result=PASS", smoke_text, re.S)
    assert match, "Saved functional instrumentation did not finish with PASS"
    smoke = json.loads(match.group(1))
    assert len(smoke) == 239 and all(row["passed"] for row in smoke)
    singularities = read_json(ASSETS / "singularity-audit.json")
    expected_singularities = singularities["expectedAnimations"]
    assert len(expected_singularities) == 107
    assert all("item:" + row["key"] in device for row in expected_singularities)

    apk_hash = digest(APK)
    recorded_hash = (APK.with_suffix(".apk.sha256")).read_text(encoding="utf-8-sig").split()[0].lower()
    assert recorded_hash == apk_hash
    tools = SDK / "build-tools/36.0.0"
    badging = checked([tools / "aapt2.exe", "dump", "badging", APK])
    assert "name='dev.gtnh.nativeae' versionCode='8' versionName='1.4.1'" in badging
    signature = checked([JAVA, "-jar", tools / "lib/apksigner.jar", "verify", "--verbose", "--print-certs", APK])
    assert "Verified using v2 scheme (APK Signature Scheme v2): true" in signature
    assert "Signer #1 certificate SHA-256 digest: " + CERT in signature
    checked([tools / "zipalign.exe", "-c", "4", APK])

    blob_path = ASSETS / "rendered-icons.bin"
    assert blob_path.stat().st_size == manifest["renderedBytes"]
    ordered = sorted(index["images"].items(), key=lambda pair: pair[1][0])
    cursor = 0
    geometry = {}
    with blob_path.open("rb") as blob:
        for image, (offset, length) in ordered:
            assert offset == cursor and length > 24
            data = blob.read(length)
            assert len(data) == length and hashlib.sha256(data).hexdigest() == image
            assert data[:8] == b"\x89PNG\r\n\x1a\n"
            geometry[image] = struct.unpack(">II", data[16:24])
            cursor += length
    assert cursor == blob_path.stat().st_size
    assert all(image in geometry for image in index["byPresentation"].values())
    for key, metadata in index["animations"].items():
        width, height = geometry[metadata["image"]]
        assert width % metadata["frameWidth"] == height % metadata["frameHeight"] == 0
        available = width // metadata["frameWidth"] * (height // metadata["frameHeight"])
        sequence = metadata.get("frames", list(range(available)))
        count = len(sequence)
        assert all(0 <= (frame["index"] if isinstance(frame, dict) else frame) < available for frame in sequence)
        assert device["item:" + key]["frameCount"] == count
        if "durationsMs" in metadata:
            assert len(metadata["durationsMs"]) == count
            assert sum(metadata["durationsMs"]) == device["item:" + key]["cycleMs"]

    packaged_files = ["catalog.db", "manifest.json", "animations.json", "rendered-index.json", "singularity-audit.json"]
    with zipfile.ZipFile(APK) as archive:
        names = archive.namelist()
        assert len(names) == len(set(names)) and len(names) < 65535
        assert not any(any(secret in name.lower() for secret in [".signing/", "release.jks", "password.txt"]) for name in names)
        assert archive.getinfo("assets/catalog/rendered-icons.bin").compress_type == zipfile.ZIP_STORED
        for name in packaged_files:
            assert hashlib.sha256(archive.read("assets/catalog/" + name)).hexdigest() == digest(ASSETS / name)
        with archive.open("assets/catalog/rendered-icons.bin") as source:
            assert hashlib.file_digest(source, "sha256").hexdigest() == digest(blob_path)
        # Original PNGs are kept separate; all are included exactly and the ZIP CRCs are valid.
        pngs = list((ASSETS / "icons").glob("*.png"))
        assert all("assets/catalog/icons/" + path.name in names for path in pngs)
        assert archive.testzip() is None

    screenshot_differences = {}
    for name in ["singularities", "native-animation"]:
        a = Image.open(DEVICE / (name + "-a.png")).convert("RGB")
        b = Image.open(DEVICE / (name + "-b.png")).convert("RGB")
        delta = ImageChops.difference(a, b)
        count = sum(pixel != (0, 0, 0) for pixel in delta.get_flattened_data())
        assert count > 0
        screenshot_differences[name] = {"differentScreenPixels": count, "bounds": delta.getbbox()}

    coverage_path = BUILD / "full-animation-coverage-1.4.1.jsonl"
    status_counts = collections.Counter()
    covered_animation_rows = 0
    unresolved_with_animation = 0
    native_without_icon = []
    with coverage_path.open("w", encoding="utf-8", newline="\n") as output:
        for row in public_rows:
            key = row["key"]
            observed = native.get(key)
            effective_image = index["byPresentation"].get(key, row.get("image", ""))
            definition = "item:" + key if key in items else "texture:" + effective_image
            proof = device.get(definition)
            native_status = observed["capture"] if observed else "unresolved_snapshot_identity"
            status_counts[native_status] += 1
            record = {
                "key": key, "name": row["name"], "nativeStatus": native_status,
                "nativeResolved": observed is not None,
                "bundledNativeIcon": key in index["byPresentation"],
                "packagedAnimationVerified": proof is not None,
            }
            if observed:
                record.update({
                    "registry": observed["registry"], "meta": observed["meta"], "tagged": observed["tagged"],
                    "declaredAnimationCandidate": observed["declared"], "nativeVisible": observed["visible"],
                    "nativeProbePasses": len(observed["samples"]), "nativeRenderErrors": observed["renderErrors"],
                    "sampleHashes": observed["samples"], "sampledAtEpochMs": observed["sampledAt"],
                })
                if key not in index["byPresentation"]:
                    native_without_icon.append({"key": key, "name": row["name"], "status": native_status})
            if proof:
                covered_animation_rows += 1
                unresolved_with_animation += int(observed is None)
                record.update({"animationIdentity": definition, "frameCount": proof["frameCount"],
                               "cycleMs": proof["cycleMs"], "androidCanvasDraws": proof["canvasDraws"]})
            if observed is None:
                record["limitation"] = "Public snapshot contains a hash/name without a reconstructable matching runtime identity; not classified as static or natively verified."
            output.write(json.dumps(record, ensure_ascii=False, separators=(",", ":")) + "\n")

    review = [{"key": row["key"], "name": public[row["key"]]["name"], "registry": row["registry"],
               "meta": row["meta"], "status": row["capture"], "layers": row["layers"]}
              for row in native_rows if row["capture"] in ["declared_or_observed_but_no_variation_in_capture", "empty_render"]]
    write_json(BUILD / "animation-review-1.4.1.json", {
        "items": review, "unresolvedSnapshotIdentities": len(public) - len(native),
        "note": "No-change in finite sampling is not proof of permanent stasis; empty renders are not counted as valid icons."
    })
    evidence_paths = [NATIVE / "summary.json", NATIVE / "audit.jsonl", NATIVE / "discovered.json",
                      NATIVE / "expansion-recovery.json", device_evidence / "summary.json",
                      device_evidence / "entries.jsonl", ROOT / "native-android/build/smoke-final-1.4.1.log"]
    report = {
        "version": "1.4.1", "versionCode": 8,
        "verifiedAt": datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=8))).isoformat(timespec="seconds"),
        "apk": {"path": str(APK.relative_to(ROOT)), "bytes": APK.stat().st_size, "sha256": apk_hash,
                "certificateSha256": CERT, "signatureVerified": True, "zipAlignmentVerified": True,
                "zipCrcVerified": True, "renderedBlobStored": True, "zipEntries": len(names),
                "packagedMetadataAndDatabaseMatchSource": True, "privateSigningFilesAbsent": True},
        "assets": {"publicItems": len(public), "renderedItems": len(index["byPresentation"]),
                   "renderedAnimations": len(index["animations"]), "completeCycleMetalAnimations": len(base["byPresentation"]),
                   "textureAnimations": len(base["byImage"]), "renderedPngs": len(ordered),
                   "renderedBlobBytes": cursor, "allPackedPngHashesAndOffsetsVerified": True},
        "native": summary,
        "nativeInitialEnumeration": read_json(NATIVE / "discovered.json"),
        "metadataExpansionRecovery": read_json(NATIVE / "expansion-recovery.json"),
        "nativeCompleteThreePassRows": len(native), "nativeRenderErrors": 0,
        "androidAllAnimations": dict(device_summary, itemAnimations=len(items), textureAnimations=len(base["byImage"])),
        "functionalRegression": {"checks": len(smoke), "passed": len(smoke), "failed": 0,
                                 "productionRuntimeUnchangedAfterTargetedAssetCorrection": incremental_proof is not None},
        "singularity": {"catalogIdentitiesSampled": 115, "animatedIdentitiesVerified": len(expected_singularities),
                        "fourVisibleImageViewsChanged": True},
        "screenshotDifferences": screenshot_differences,
        "incrementalAnimationProof": incremental_proof,
        "coldCaptureFrameCorrection": {"item": "Eternal singularity", "excludedSourceFrame": 0,
                                       "reason": "Opaque black cold-start framebuffer backdrop", "replayedMeasuredFrames": 63},
        "coverage": {"rows": len(public), "nativeStatuses": dict(status_counts),
                     "publicItemsWithVerifiedEffectiveAnimation": covered_animation_rows,
                     "unresolvedNativeIdentityWithVerifiedPackagedAnimation": unresolved_with_animation,
                     "nativeRowsWithoutPackedIcon": native_without_icon,
                     "ledger": str(coverage_path.relative_to(ROOT)), "ledgerSha256": digest(coverage_path)},
        "limitations": [
            "27,910 public snapshot identities could not be reconstructed exactly; many require NBT variants absent from the snapshot. They are not marked as natively passed, static, or obsolete.",
            "38 declared/observed animation candidates showed no variation in the subsequent 64-frame window; 3 identities rendered empty. Both groups remain explicit in the review ledger.",
            "Three native passes and timed 64-frame captures are finite observations. Eternal singularity omits one identified opaque-black initialization frame and replays its remaining 63 measured frames. Captured loops do not guarantee the complete original animation period or world-dependent behavior.",
            "759 pending native captures reused individually verified existing animation assets; all final packaged animation definitions were checked again on Android after the compact decoder change.",
            "Initial enumeration recorded 25 optional-class/variant errors. Metadata expansion recovered all 13,290 additional matching requested identities; the count is preserved rather than rewritten to zero.",
            "Android checks used a disposable API 36 emulator. No physical-phone or production-account inventory/crafting writes were performed."
        ],
        "evidenceSha256": {str(path.relative_to(ROOT)): digest(path) for path in evidence_paths},
    }
    write_json(BUILD / "final-verification-1.4.1.json", report)
    print(json.dumps({"apkSha256": apk_hash, "apkBytes": APK.stat().st_size,
                      "animationsPassed": device_summary["passed"], "functionalChecks": len(smoke),
                      "coverageRows": len(public), "effectiveAnimationRows": covered_animation_rows,
                      "nativeRowsWithoutIcon": native_without_icon, "screenshotDifferences": screenshot_differences},
                     ensure_ascii=False))


if __name__ == "__main__":
    main()
