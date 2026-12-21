import argparse
import json
from ascii_package import inspect

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("package")
    args = parser.parse_args()
    print(json.dumps(inspect(args.package), ensure_ascii=False, indent=2))
