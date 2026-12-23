import argparse
import json
from .analyzer import analyze_model, AnalysisError

def main():
    parser = argparse.ArgumentParser(description="Inspect a 3D model for Zira.")
    parser.add_argument("model", help="Local GLB, GLTF, OBJ, or STL file")
    parser.add_argument("--output", help="Optional JSON report path")
    args = parser.parse_args()
    try:
        report = analyze_model(args.model)
    except AnalysisError as exc:
        parser.error(str(exc))
    rendered = json.dumps(report, indent=2)
    if args.output:
        with open(args.output, "w", encoding="utf-8") as f:
            f.write(rendered + "\n")
    else:
        print(rendered)

if __name__ == "__main__":
    main()
