"""对 README 配图做脱敏：掩盖真实密钥、内部供应商地址、请求/响应正文。
仅用于生成 docs/images 下的公开配图，不参与程序运行。
图片为 1910x925，坐标经像素分析精确定位。
"""
from PIL import Image, ImageDraw
import os

BASE = "D:/AIworkspace/WaLiAPI-main/WaLiAPI-main/unigate/docs/images"
BG = (15, 20, 32)        # 面板底色
CODE_BG = (11, 18, 32)   # 代码块底色
SUB = (120, 132, 152)    # 提示文字颜色


def cover(img, box, label="", fill=BG):
    """用背景色覆盖矩形区域，可选居中写入提示文字。"""
    d = ImageDraw.Draw(img)
    d.rectangle(box, fill=fill)
    if label:
        x1, y1, x2, y2 = box
        cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
        d.text((cx - len(label) * 5, cy - 7), label, fill=SUB)


# 02-channels.png：两行 Base URL 中的供应商专属域名（y≈252-260 / y≈308-318）
im = Image.open(f"{BASE}/02-channels.png").convert("RGB")
cover(im, (748, 246, 1165, 268))
cover(im, (748, 302, 1165, 324))
im.save(f"{BASE}/02-channels.png")

# 04-apikeys.png：真实数据面密钥（y≈308-318）
im = Image.open(f"{BASE}/04-apikeys.png").convert("RGB")
cover(im, (470, 300, 900, 326))
im.save(f"{BASE}/04-apikeys.png")

# 06-audit-logs.png：请求体（含系统提示词）与响应体（含模型回答）
im = Image.open(f"{BASE}/06-audit-logs.png").convert("RGB")
cover(im, (328, 600, 1705, 668), label="[ redacted ]", fill=CODE_BG)
cover(im, (328, 716, 1705, 915), label="[ redacted ]", fill=CODE_BG)
im.save(f"{BASE}/06-audit-logs.png")

for f in ("_crop_key.png", "_crop_log.png", "_crop_ch.png",
          "_v_key.png", "_v_log.png", "_v_ch.png"):
    p = f"{BASE}/{f}"
    if os.path.exists(p):
        os.remove(p)

print("脱敏完成")
