#!/usr/bin/env python3
"""Compare a single synthetic request to a copied success report. No file or network access."""
import hashlib
import re
import sys

def check(request: str, receipt: str) -> str:
    original = re.fullmatch(r"(dot|chat|codex) ([A-Z0-9]{8}) (虚构：[㐀-䶿一-鿿A-Za-z0-9，。？！、；：‘’“”（）《》 ]{1,96})", request)
    if not original or original[3].startswith("虚构： ") or original[3].endswith(" "):
        raise ValueError("请求不是支持的单行测试文本")
    returned = re.fullmatch(
        r"(VERIFIED|REPLAY_VERIFIED|RECOVERED) (dot|chat|codex) ([A-Z0-9]{8}) bytes=([1-9][0-9]{0,3}) sha256=([0-9a-f]{64})"
        r"(?: open=(OPEN_DISPATCHED|APP_UNAVAILABLE|APP_UNTRUSTED|APPROVAL_REQUIRED|OPEN_DENIED|LOCATION_DENIED))?",receipt)
    if not returned: raise ValueError("未收到有效的成功回执")
    if (original[1],original[2]) != (returned[2],returned[3]):
        raise ValueError("来源标签或编号不一致")
    data = original[3].encode("utf-8")
    if str(len(data))!=returned[4] or hashlib.sha256(data).hexdigest()!=returned[5]:
        raise ValueError("字节数或正文摘要不一致")
    return f"匹配 {returned[1]} · {len(data)} 字节 · {returned[6] or '未报告打开'}\n只校验文本一致性，不能证明设备身份、授权来源或前台画面。"

if __name__ == "__main__":
    try:
        if len(sys.argv)!=1: raise ValueError("从标准输入依次提供请求和回执两行，避免写入命令历史")
        print(check(input(), input()))
    except (ValueError, EOFError) as exc:
        print(f"未通过。{exc}",file=sys.stderr)
        raise SystemExit(1)
