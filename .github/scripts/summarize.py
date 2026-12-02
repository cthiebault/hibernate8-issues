import sys
import xml.etree.ElementTree as ET
from pathlib import Path

results, version = Path(sys.argv[1]), sys.argv[2]
reports = sorted(results.glob("TEST-*.xml"))
print(f"### Hibernate ORM {version}\n")
if not reports:
    print("No test results: the build failed before the tests ran.")
    sys.exit()

print("| Test | Result |")
print("|---|---|")
for report in reports:
    for case in ET.parse(report).getroot().iter("testcase"):
        name = f"{case.get('classname').rsplit('.', 1)[-1]}.{case.get('name').split('(')[0]}"
        if case.find("failure") is not None or case.find("error") is not None:
            result = "fails"
        elif case.find("skipped") is not None:
            result = "skipped"
        else:
            result = "passes"
        print(f"| `{name}` | {result} |")
