"""Check that each installable APK contains native speech libraries for arm64-v8a only."""
import sys
from pathlib import Path
from zipfile import ZipFile

ARCH = {"arm64-v8a": (2, 183)}
variant = sys.argv[1]
directory = Path("app/build/outputs/apk") / variant
for name in ["arm64-v8a", "universal"]:
    apk = directory / f"app-{name}-{variant}.apk"
    expected = {"arm64-v8a"}
    with ZipFile(apk) as package:
        libraries = [p for p in package.namelist() if p.startswith("lib/") and p.endswith(".so")]
        packaged = {p.split("/")[1] for p in libraries}
        if packaged != expected:
            sys.exit(f"{apk}: expected {expected}, found {packaged}")
        for abi in expected:
            required = ["libsherpa-onnx-jni.so", "libonnxruntime.so", "libllama_server.so"]
            for library in required:
                with package.open(f"lib/{abi}/{library}") as binary:
                    header = binary.read(20)
                if header[:4] != b"\x7fELF" or (header[4], int.from_bytes(header[18:20], "little")) != ARCH[abi]:
                    sys.exit(f"{apk}: incorrect binary for {abi}/{library}")
    print(f"{apk.name}: {', '.join(sorted(packaged))}")
