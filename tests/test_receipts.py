#!/usr/bin/env python3
import sys
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"tools"))
from check_receipt import check

sample = "dot A7K4N6P9 虚构：月球图书馆每周三借出一朵云。"
valid = ("VERIFIED dot A7K4N6P9 bytes=51 sha256="
         "a2679b49c70cbbbb88b60b9ba4f392567f5f90b7c9ebdb3956be8dd829f9cb6d")
for label in ("VERIFIED","REPLAY_VERIFIED","RECOVERED"):
    for opened in ("", " open=OPEN_DISPATCHED", " open=APP_UNAVAILABLE", " open=APP_UNTRUSTED",
                   " open=APPROVAL_REQUIRED", " open=OPEN_DENIED", " open=LOCATION_DENIED"):
        good=valid.replace("VERIFIED",label)+opened
        assert check(sample,good).startswith("匹配")
for bad in (valid[:-1]+"a",valid.replace("bytes=51","bytes=52"),valid.replace("dot","chat"),
            valid.replace("A7K4N6P9","A7K4N6P8"),valid+" open=SCREEN_CONFIRMED",
            "IO_ERROR",valid+"\n",valid+" extra", "HISTORY "+valid):
    try: check(sample,bad)
    except ValueError: pass
    else: raise AssertionError("Unexpectedly accepted an invalid receipt")
print("PASS  receipt comparison, 21 valid and 9 invalid cases")
