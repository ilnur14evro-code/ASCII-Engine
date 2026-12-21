import argparse
from ascii_package import inspect

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("package")
    parser.add_argument("--public-key", help="PEM RSA public key; requires a valid signature")
    args = parser.parse_args()
    result = inspect(args.package, args.public_key)
    print("OK", result["type"], result["id"], result["version"])
