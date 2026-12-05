#!/usr/bin/env python3
"""Sanity check for generated .xlsx files produced by the unit tests."""
import sys
import zipfile
from openpyxl import load_workbook

def main(paths):
    if not paths:
        print("No xlsx files supplied")
        return 0
    for path in paths:
        print(f"== {path}")
        with zipfile.ZipFile(path) as zf:
            bad = zf.testzip()
            assert bad is None, f"corrupt zip entry: {bad}"
            names = zf.namelist()
            for required in ("[Content_Types].xml", "xl/workbook.xml", "xl/styles.xml"):
                assert required in names, f"missing {required} in {names}"
        wb = load_workbook(path)
        print("sheets:", wb.sheetnames)
        for ws in wb.worksheets:
            print(f"  - {ws.title}: dims={ws.dimensions} merged={len(ws.merged_cells.ranges)}")
        first = wb.worksheets[0]
        values = [c.value for row in first.iter_rows(min_row=1, max_row=min(6, first.max_row)) for c in row if c.value is not None]
        print("  first cells:", values[:12])
        assert any(isinstance(v, str) and "BELANJA" in v.upper() for v in values), "title missing"
        total_qty = 0
        for row in first.iter_rows():
            for cell in row:
                if isinstance(cell.value, (int, float)):
                    total_qty += cell.value
        print("  numeric sum:", total_qty)
        assert total_qty > 0, "no numeric data"
    print("OK")
    return 0

if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
