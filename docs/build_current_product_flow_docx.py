from __future__ import annotations

import math
import os
from pathlib import Path
from typing import Iterable, Sequence

from PIL import Image, ImageDraw, ImageFont
from docx import Document
from docx.enum.section import WD_SECTION
from docx.enum.table import WD_CELL_VERTICAL_ALIGNMENT, WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Inches, Pt, RGBColor


ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / "docs"
EVIDENCE = ROOT / "engineering" / "evidence"
ASSETS = DOCS / ".current_product_flow_assets"
ASSETS.mkdir(parents=True, exist_ok=True)

OUTPUT = DOCS / "医疗沟通Agent当前产品流程与跨端信息查看说明_v1.1_2026-07-23.docx"

FONT_CJK_REGULAR = "/System/Library/Fonts/STHeiti Light.ttc"
FONT_CJK_BOLD = "/System/Library/Fonts/STHeiti Medium.ttc"
FONT_LATIN = "/System/Library/Fonts/Supplemental/Arial.ttf"
if not Path(FONT_LATIN).exists():
    FONT_LATIN = FONT_CJK_REGULAR

NAVY = "0F1B2D"
BLUE = "2563EB"
TEAL = "0F766E"
GOLD = "B45309"
GREEN = "166534"
RED = "B91C1C"
INK = "172033"
MUTED = "667085"
LIGHT_BLUE = "EAF2FF"
LIGHT_TEAL = "E8F7F4"
LIGHT_GOLD = "FFF5E7"
LIGHT_GRAY = "F3F5F7"
WHITE = "FFFFFF"
BORDER = "D8DEE8"


def rgb(value: str) -> RGBColor:
    return RGBColor.from_string(value)


def pil_font(size: int, bold: bool = False) -> ImageFont.FreeTypeFont:
    # Use system CJK fonts that are present on the current macOS installation.
    font_path = FONT_CJK_BOLD if bold else FONT_CJK_REGULAR
    return ImageFont.truetype(font_path, size=size)


def wrap_text(draw: ImageDraw.ImageDraw, text: str, font: ImageFont.FreeTypeFont, max_width: int) -> str:
    lines: list[str] = []
    for paragraph in text.split("\n"):
        if not paragraph:
            lines.append("")
            continue
        current = ""
        for char in paragraph:
            candidate = current + char
            if draw.textbbox((0, 0), candidate, font=font)[2] <= max_width:
                current = candidate
            else:
                if current:
                    lines.append(current)
                current = char
        if current:
            lines.append(current)
    return "\n".join(lines)


def draw_box(
    draw: ImageDraw.ImageDraw,
    box: tuple[int, int, int, int],
    title: str,
    detail: str,
    fill: str,
    stroke: str,
    title_color: str = INK,
    detail_color: str = MUTED,
    radius: int = 24,
) -> None:
    x1, y1, x2, y2 = box
    draw.rounded_rectangle(box, radius=radius, fill=f"#{fill}", outline=f"#{stroke}", width=3)
    title_font = pil_font(31, True)
    detail_font = pil_font(23, False)
    title_text = wrap_text(draw, title, title_font, x2 - x1 - 44)
    detail_text = wrap_text(draw, detail, detail_font, x2 - x1 - 44)
    title_bbox = draw.multiline_textbbox((0, 0), title_text, font=title_font, spacing=5, align="center")
    detail_bbox = draw.multiline_textbbox((0, 0), detail_text, font=detail_font, spacing=5, align="center")
    total_h = (title_bbox[3] - title_bbox[1]) + 12 + (detail_bbox[3] - detail_bbox[1])
    y = y1 + (y2 - y1 - total_h) / 2
    draw.multiline_text(
        ((x1 + x2) / 2, y), title_text, font=title_font, fill=f"#{title_color}",
        anchor="ma", align="center", spacing=5,
    )
    y += (title_bbox[3] - title_bbox[1]) + 12
    draw.multiline_text(
        ((x1 + x2) / 2, y), detail_text, font=detail_font, fill=f"#{detail_color}",
        anchor="ma", align="center", spacing=5,
    )


def draw_arrow(
    draw: ImageDraw.ImageDraw,
    start: tuple[int, int],
    end: tuple[int, int],
    color: str = MUTED,
    width: int = 5,
    label: str | None = None,
    label_offset: tuple[int, int] = (0, -20),
) -> None:
    draw.line([start, end], fill=f"#{color}", width=width)
    angle = math.atan2(end[1] - start[1], end[0] - start[0])
    head = 18
    p1 = (
        end[0] - head * math.cos(angle - math.pi / 6),
        end[1] - head * math.sin(angle - math.pi / 6),
    )
    p2 = (
        end[0] - head * math.cos(angle + math.pi / 6),
        end[1] - head * math.sin(angle + math.pi / 6),
    )
    draw.polygon([end, p1, p2], fill=f"#{color}")
    if label:
        font = pil_font(19, False)
        mx = (start[0] + end[0]) / 2 + label_offset[0]
        my = (start[1] + end[1]) / 2 + label_offset[1]
        bbox = draw.textbbox((0, 0), label, font=font)
        padding = 7
        draw.rounded_rectangle(
            (mx - (bbox[2] - bbox[0]) / 2 - padding, my - 15,
             mx + (bbox[2] - bbox[0]) / 2 + padding, my + 15),
            radius=8, fill="#FFFFFF",
        )
        draw.text((mx, my), label, font=font, fill=f"#{MUTED}", anchor="mm")


def build_architecture_diagram(path: Path) -> None:
    image = Image.new("RGB", (1600, 900), "white")
    draw = ImageDraw.Draw(image)
    band_font = pil_font(25, True)
    draw.text((55, 36), "使用端", font=band_font, fill=f"#{BLUE}")
    draw_box(draw, (45, 85, 340, 260), "患者手机 H5", "诊前填写\n查看批准小结", LIGHT_BLUE, BLUE)
    draw_box(draw, (390, 85, 685, 260), "医生 Web", "审核草稿\n确认并发布", LIGHT_TEAL, TEAL)
    draw_box(draw, (735, 85, 1030, 260), "管理员 Web", "创建就诊\n生成访问入口", LIGHT_GOLD, GOLD)
    draw_box(draw, (1110, 85, 1555, 260), "RK3576 翻译机", "诊前三页面导航\n麦克风／屏幕／设备控制", "E8EEFF", NAVY)

    draw.rounded_rectangle((185, 405, 1415, 830), radius=32, fill="#F7F9FC", outline=f"#{BORDER}", width=4)
    draw.text((230, 438), "本地电脑（当前临时充当云端）", font=pil_font(31, True), fill=f"#{NAVY}")
    draw_box(draw, (245, 515, 720, 735), "HTTP 业务服务 · 8780", "管理员页／医生页／患者 H5\n诊前与诊后安全接口／二维码", LIGHT_BLUE, BLUE)
    draw_box(draw, (880, 515, 1355, 735), "实时流式服务 · 8765", "PCM 音频／会话事件\n模拟识别／翻译／实体／TTS PCM", LIGHT_TEAL, TEAL)
    draw.text((800, 780), "同一 Visit ID 关联诊前、诊中记录与诊后版本", font=pil_font(23, False), fill=f"#{MUTED}", anchor="mm")

    draw_arrow(draw, (190, 260), (395, 515), BLUE, label="同一 Wi-Fi／局域网", label_offset=(-10, -12))
    draw_arrow(draw, (535, 260), (540, 515), TEAL, label="浏览器 HTTPS/HTTP", label_offset=(85, 0))
    draw_arrow(draw, (880, 260), (650, 515), GOLD, label="浏览器", label_offset=(10, -12))
    draw_arrow(draw, (1260, 260), (1120, 515), NAVY, label="USB ADB reverse · 8765", label_offset=(120, -12))
    draw_arrow(draw, (1400, 260), (700, 515), NAVY, label="USB ADB reverse · 8780", label_offset=(45, 20))
    image.save(path, quality=95)


def workflow_node(draw: ImageDraw.ImageDraw, box: tuple[int, int, int, int], num: str, title: str, detail: str, fill: str, stroke: str) -> None:
    x1, y1, x2, y2 = box
    draw.rounded_rectangle(box, radius=22, fill=f"#{fill}", outline=f"#{stroke}", width=3)
    draw.ellipse((x1 + 18, y1 + 18, x1 + 68, y1 + 68), fill=f"#{stroke}")
    draw.text((x1 + 43, y1 + 43), num, font=pil_font(22, True), fill="white", anchor="mm")
    draw.text((x1 + 84, y1 + 24), title, font=pil_font(26, True), fill=f"#{INK}")
    wrapped = wrap_text(draw, detail, pil_font(20, False), x2 - x1 - 110)
    draw.multiline_text((x1 + 84, y1 + 64), wrapped, font=pil_font(20, False), fill=f"#{MUTED}", spacing=4)


def build_workflow_diagram(path: Path) -> None:
    image = Image.new("RGB", (1600, 900), "white")
    draw = ImageDraw.Draw(image)
    stages = [
        ("① 诊前", BLUE, 55),
        ("② 诊中", TEAL, 330),
        ("③ 诊后", GOLD, 605),
    ]
    for label, color, y in stages:
        draw.rounded_rectangle((35, y, 190, y + 220), radius=25, fill=f"#{color}")
        draw.multiline_text((112, y + 110), label.replace(" ", "\n"), font=pil_font(31, True), fill="white", anchor="mm", align="center", spacing=8)

    pre_boxes = [(230, 55, 520, 275), (555, 55, 845, 275), (880, 55, 1170, 275), (1205, 55, 1530, 275)]
    workflow_node(draw, pre_boxes[0], "1", "创建就诊", "管理员 Web 建立 Visit ID", LIGHT_BLUE, BLUE)
    workflow_node(draw, pre_boxes[1], "2", "患者填写", "手机扫码填写病史与关注项", LIGHT_BLUE, BLUE)
    workflow_node(draw, pre_boxes[2], "3", "双重授权", "AI 辅助 + 采音均同意", LIGHT_BLUE, BLUE)
    workflow_node(draw, pre_boxes[3], "4", "医生查看", "RK 查看摘要与完整诊前信息", LIGHT_BLUE, BLUE)
    for a, b in zip(pre_boxes, pre_boxes[1:]):
        draw_arrow(draw, (a[2], 165), (b[0], 165), BLUE, width=4)

    mid_boxes = [(230, 330, 545, 550), (590, 330, 905, 550), (950, 330, 1265, 550), (1310, 330, 1530, 550)]
    workflow_node(draw, mid_boxes[0], "5", "开始诊中", "自动切换到实时翻译页", LIGHT_TEAL, TEAL)
    workflow_node(draw, mid_boxes[1], "6", "选择说话人", "牙医说／患者说共用麦克风", LIGHT_TEAL, TEAL)
    workflow_node(draw, mid_boxes[2], "7", "流式处理", "采音 → 识别 → 翻译 → 实体", LIGHT_TEAL, TEAL)
    workflow_node(draw, mid_boxes[3], "8", "屏幕反馈", "原文、译文与状态", LIGHT_TEAL, TEAL)
    for a, b in zip(mid_boxes, mid_boxes[1:]):
        draw_arrow(draw, (a[2], 440), (b[0], 440), TEAL, width=4)

    post_boxes = [(230, 605, 520, 825), (555, 605, 845, 825), (880, 605, 1170, 825), (1205, 605, 1530, 825)]
    workflow_node(draw, post_boxes[0], "9", "结束会话", "停止采音并生成双草稿", LIGHT_GOLD, GOLD)
    workflow_node(draw, post_boxes[1], "10", "医生审核", "Web 核对实体、费用与计划", LIGHT_GOLD, GOLD)
    workflow_node(draw, post_boxes[2], "11", "人工批准", "未批准内容不得展示", LIGHT_GOLD, GOLD)
    workflow_node(draw, post_boxes[3], "12", "患者查看", "RK 与患者 H5 显示批准版本", LIGHT_GOLD, GOLD)
    for a, b in zip(post_boxes, post_boxes[1:]):
        draw_arrow(draw, (a[2], 715), (b[0], 715), GOLD, width=4)

    draw_arrow(draw, (1515, 275), (250, 330), NAVY, width=4, label="开始", label_offset=(0, -14))
    draw_arrow(draw, (1515, 550), (250, 605), NAVY, width=4, label="结束", label_offset=(0, -14))
    image.save(path, quality=95)


def build_postvisit_composite(path: Path) -> None:
    pending = Image.open(EVIDENCE / "rk-three-stage-postvisit-pending.png").convert("RGB")
    published = Image.open(EVIDENCE / "rk-three-stage-postvisit-published.png").convert("RGB")
    canvas = Image.new("RGB", (1600, 610), "white")
    draw = ImageDraw.Draw(canvas)
    draw.text((390, 35), "医生批准前", font=pil_font(29, True), fill=f"#{GOLD}", anchor="mm")
    draw.text((1210, 35), "医生批准后", font=pil_font(29, True), fill=f"#{GREEN}", anchor="mm")
    for src, x in [(pending, 20), (published, 820)]:
        src.thumbnail((760, 500), Image.Resampling.LANCZOS)
        y = 82 + (500 - src.height) // 2
        canvas.paste(src, (x + (760 - src.width) // 2, y))
        draw.rounded_rectangle((x, 75, x + 760, 585), radius=18, outline=f"#{BORDER}", width=3)
    canvas.save(path, quality=95)


def build_web_composite(path: Path) -> None:
    doctor = Image.open(EVIDENCE / "dentist-review-desktop.png").convert("RGB")
    patient = Image.open(EVIDENCE / "patient-h5-approved-summary-mobile.png").convert("RGB")
    canvas = Image.new("RGB", (1600, 920), "white")
    draw = ImageDraw.Draw(canvas)
    draw.text((550, 34), "医生 Web：审核与发布", font=pil_font(29, True), fill=f"#{TEAL}", anchor="mm")
    draw.text((1350, 34), "患者 H5：只看批准版本", font=pil_font(29, True), fill=f"#{BLUE}", anchor="mm")
    doctor.thumbnail((1080, 800), Image.Resampling.LANCZOS)
    patient.thumbnail((390, 800), Image.Resampling.LANCZOS)
    canvas.paste(doctor, (25, 90 + (800 - doctor.height) // 2))
    canvas.paste(patient, (1195, 90 + (800 - patient.height) // 2))
    draw.rounded_rectangle((20, 82, 1115, 905), radius=18, outline=f"#{BORDER}", width=3)
    draw.rounded_rectangle((1180, 82, 1590, 905), radius=18, outline=f"#{BORDER}", width=3)
    canvas.save(path, quality=95)


def build_patient_previsit_h5(path: Path) -> None:
    """Draw the current patient H5 as two mobile scroll positions."""
    canvas = Image.new("RGB", (1600, 1050), "white")
    draw = ImageDraw.Draw(canvas)
    draw.text(
        (800, 42), "患者诊前 H5：填写结构化信息并完成双重授权",
        font=pil_font(35, True), fill=f"#{NAVY}", anchor="mm",
    )

    panels = [(90, 125, 750, 1010), (850, 125, 1510, 1010)]
    labels = [("① 填写诊前信息", BLUE), ("② 授权并提交", TEAL)]
    for (x1, y1, x2, y2), (label, color) in zip(panels, labels):
        draw.rounded_rectangle((x1, y1, x2, y2), radius=28, fill="#F8FAFC", outline=f"#{BORDER}", width=4)
        draw.rounded_rectangle((x1 + 18, y1 - 30, x1 + 255, y1 + 22), radius=20, fill=f"#{color}")
        draw.text((x1 + 136, y1 - 4), label, font=pil_font(23, True), fill="white", anchor="mm")

        draw.rounded_rectangle((x1 + 18, y1 + 28, x2 - 18, y1 + 126), radius=18, fill=f"#{NAVY}")
        draw.text((x1 + 42, y1 + 54), "牙科就诊助手", font=pil_font(26, True), fill="white")
        draw.text((x1 + 42, y1 + 90), "诊前信息与诊后小结", font=pil_font(18, False), fill="#CBD5E1")
        draw.rounded_rectangle((x2 - 160, y1 + 52, x2 - 42, y1 + 104), radius=12, fill="white")
        draw.text((x2 - 101, y1 + 78), "中文", font=pil_font(19, False), fill=f"#{INK}", anchor="mm")

        draw.rounded_rectangle((x1 + 28, y1 + 145, x2 - 28, y1 + 198), radius=12, fill="#EAF7EE")
        draw.text((x1 + 48, y1 + 171), "演示患者 · Dr. Anan", font=pil_font(19, False), fill=f"#{GREEN}", anchor="lm")

    # Left panel: current structured questionnaire fields.
    x1, y1, x2, _ = panels[0]
    draw.text((x1 + 34, y1 + 228), "诊前轻问诊", font=pil_font(31, True), fill=f"#{INK}")
    draw.text((x1 + 34, y1 + 272), "请填写您本人了解的信息；AI 不判断适合什么治疗。", font=pil_font(18, False), fill=f"#{MUTED}")

    def field(box, label, value="", required=False):
        bx1, by1, bx2, by2 = box
        draw.text((bx1, by1), f"{label}{' *' if required else ''}", font=pil_font(18, True), fill=f"#{INK}")
        draw.rounded_rectangle((bx1, by1 + 28, bx2, by2), radius=12, fill="white", outline=f"#{BORDER}", width=2)
        if value:
            draw.text((bx1 + 16, by1 + 51), value, font=pil_font(18, False), fill="#98A2B3")

    field((x1 + 34, y1 + 315, x2 - 34, y1 + 425), "本次目标与最关注的问题", "例如：了解右下后牙咬合痛原因", True)
    field((x1 + 34, y1 + 448, x2 - 34, y1 + 558), "疼痛、开始时间、诱因及其他症状", "例如：疼痛两周，咬硬物时明显", True)
    col_w = 274
    field((x1 + 34, y1 + 582, x1 + 34 + col_w, y1 + 680), "既往牙科操作", "补牙、拔牙等")
    field((x1 + 352, y1 + 582, x2 - 34, y1 + 680), "疾病史", "高血压、糖尿病等")
    field((x1 + 34, y1 + 704, x1 + 34 + col_w, y1 + 802), "过敏史", "药物或材料")
    field((x1 + 352, y1 + 704, x2 - 34, y1 + 802), "当前用药", "名称与剂量")
    draw.text((x1 + 34, y1 + 838), "向下继续填写妊娠、麻醉和出血风险", font=pil_font(18, False), fill=f"#{BLUE}")

    # Right panel: explanation preferences, consents and submission.
    x1, y1, x2, _ = panels[1]
    draw.text((x1 + 34, y1 + 228), "希望牙医重点解释", font=pil_font(29, True), fill=f"#{INK}")

    def check_row(y, text, checked=True, color=TEAL):
        draw.rounded_rectangle((x1 + 36, y, x2 - 36, y + 64), radius=13, fill="white", outline=f"#{BORDER}", width=2)
        draw.rounded_rectangle((x1 + 54, y + 18, x1 + 82, y + 46), radius=6, fill=f"#{color}" if checked else "white", outline=f"#{color}", width=2)
        if checked:
            draw.line([(x1 + 60, y + 32), (x1 + 67, y + 39), (x1 + 78, y + 25)], fill="white", width=4)
        draw.text((x1 + 103, y + 32), text, font=pil_font(20, False), fill=f"#{INK}", anchor="lm")

    check_row(y1 + 285, "费用构成")
    check_row(y1 + 361, "恢复时间和准备事项")
    check_row(y1 + 437, "可选择的治疗路径")
    draw.text((x1 + 34, y1 + 528), "AI 辅助与采音授权", font=pil_font(29, True), fill=f"#{INK}")

    consent_1 = "同意本次就诊使用 AI 辅助整理和翻译；可随时退出。"
    consent_2 = "同意本次沟通采音；工程验证不保存原始录音。"
    for y, text_value in [(y1 + 580, consent_1), (y1 + 680, consent_2)]:
        draw.rounded_rectangle((x1 + 36, y, x2 - 36, y + 84), radius=13, fill="white", outline=f"#{BORDER}", width=2)
        draw.rounded_rectangle((x1 + 54, y + 27, x1 + 82, y + 55), radius=6, fill=f"#{TEAL}")
        draw.line([(x1 + 60, y + 41), (x1 + 67, y + 48), (x1 + 78, y + 34)], fill="white", width=4)
        wrapped = wrap_text(draw, text_value, pil_font(19, False), 500)
        draw.multiline_text((x1 + 103, y + 19), wrapped, font=pil_font(19, False), fill=f"#{INK}", spacing=4)

    draw.rounded_rectangle((x1 + 36, y1 + 795, x2 - 36, y1 + 865), radius=16, fill=f"#{TEAL}")
    draw.text((800 + 380, y1 + 830), "提交诊前信息", font=pil_font(24, True), fill="white", anchor="mm")
    canvas.save(path, quality=95)


def set_run_font(run, size: float | None = None, color: str | None = None, bold: bool | None = None, italic: bool | None = None, name: str = "Arial Unicode MS") -> None:
    run.font.name = name
    run._element.get_or_add_rPr().rFonts.set(qn("w:ascii"), name)
    run._element.get_or_add_rPr().rFonts.set(qn("w:hAnsi"), name)
    run._element.get_or_add_rPr().rFonts.set(qn("w:eastAsia"), name)
    run._element.get_or_add_rPr().rFonts.set(qn("w:cs"), name)
    if size is not None:
        run.font.size = Pt(size)
    if color is not None:
        run.font.color.rgb = rgb(color)
    if bold is not None:
        run.bold = bold
    if italic is not None:
        run.italic = italic


def set_style_font(style, name: str = "Arial Unicode MS", size: float | None = None, color: str | None = None, bold: bool | None = None) -> None:
    style.font.name = name
    style._element.get_or_add_rPr().rFonts.set(qn("w:ascii"), name)
    style._element.get_or_add_rPr().rFonts.set(qn("w:hAnsi"), name)
    style._element.get_or_add_rPr().rFonts.set(qn("w:eastAsia"), name)
    style._element.get_or_add_rPr().rFonts.set(qn("w:cs"), name)
    if size is not None:
        style.font.size = Pt(size)
    if color is not None:
        style.font.color.rgb = rgb(color)
    if bold is not None:
        style.font.bold = bold


def configure_styles(doc: Document) -> None:
    styles = doc.styles
    normal = styles["Normal"]
    set_style_font(normal, size=11, color=INK)
    normal.paragraph_format.space_before = Pt(0)
    normal.paragraph_format.space_after = Pt(6)
    normal.paragraph_format.line_spacing = 1.10

    for name, size, color, before, after in [
        ("Heading 1", 16, BLUE, 16, 8),
        ("Heading 2", 13, BLUE, 12, 6),
        ("Heading 3", 12, "1F4D78", 8, 4),
    ]:
        style = styles[name]
        set_style_font(style, size=size, color=color, bold=True)
        style.paragraph_format.space_before = Pt(before)
        style.paragraph_format.space_after = Pt(after)
        style.paragraph_format.keep_with_next = True

    caption = styles["Caption"]
    set_style_font(caption, size=9, color=MUTED, bold=False)
    caption.paragraph_format.space_before = Pt(3)
    caption.paragraph_format.space_after = Pt(8)
    caption.paragraph_format.alignment = WD_ALIGN_PARAGRAPH.CENTER


def set_repeat_table_header(row) -> None:
    tr_pr = row._tr.get_or_add_trPr()
    tbl_header = OxmlElement("w:tblHeader")
    tbl_header.set(qn("w:val"), "true")
    tr_pr.append(tbl_header)


def set_cell_shading(cell, fill: str) -> None:
    tc_pr = cell._tc.get_or_add_tcPr()
    shd = tc_pr.find(qn("w:shd"))
    if shd is None:
        shd = OxmlElement("w:shd")
        tc_pr.append(shd)
    shd.set(qn("w:fill"), fill)


def set_cell_margins(cell, top: int = 100, start: int = 120, bottom: int = 100, end: int = 120) -> None:
    tc = cell._tc
    tc_pr = tc.get_or_add_tcPr()
    tc_mar = tc_pr.first_child_found_in("w:tcMar")
    if tc_mar is None:
        tc_mar = OxmlElement("w:tcMar")
        tc_pr.append(tc_mar)
    for tag, value in (("top", top), ("start", start), ("bottom", bottom), ("end", end)):
        node = tc_mar.find(qn(f"w:{tag}"))
        if node is None:
            node = OxmlElement(f"w:{tag}")
            tc_mar.append(node)
        node.set(qn("w:w"), str(value))
        node.set(qn("w:type"), "dxa")


def set_table_geometry(table, widths_dxa: Sequence[int], indent_dxa: int = 120) -> None:
    total = sum(widths_dxa)
    table.autofit = False
    table.alignment = WD_TABLE_ALIGNMENT.LEFT
    tbl = table._tbl
    tbl_pr = tbl.tblPr
    tbl_w = tbl_pr.find(qn("w:tblW"))
    if tbl_w is None:
        tbl_w = OxmlElement("w:tblW")
        tbl_pr.append(tbl_w)
    tbl_w.set(qn("w:w"), str(total))
    tbl_w.set(qn("w:type"), "dxa")
    tbl_ind = tbl_pr.find(qn("w:tblInd"))
    if tbl_ind is None:
        tbl_ind = OxmlElement("w:tblInd")
        tbl_pr.append(tbl_ind)
    tbl_ind.set(qn("w:w"), str(indent_dxa))
    tbl_ind.set(qn("w:type"), "dxa")
    layout = tbl_pr.find(qn("w:tblLayout"))
    if layout is None:
        layout = OxmlElement("w:tblLayout")
        tbl_pr.append(layout)
    layout.set(qn("w:type"), "fixed")

    grid = tbl.tblGrid
    for child in list(grid):
        grid.remove(child)
    for width in widths_dxa:
        col = OxmlElement("w:gridCol")
        col.set(qn("w:w"), str(width))
        grid.append(col)
    for row in table.rows:
        for idx, cell in enumerate(row.cells):
            width = widths_dxa[min(idx, len(widths_dxa) - 1)]
            tc_pr = cell._tc.get_or_add_tcPr()
            tc_w = tc_pr.find(qn("w:tcW"))
            if tc_w is None:
                tc_w = OxmlElement("w:tcW")
                tc_pr.append(tc_w)
            tc_w.set(qn("w:w"), str(width))
            tc_w.set(qn("w:type"), "dxa")
            set_cell_margins(cell)


def set_table_borders(table, color: str = BORDER, size: int = 6) -> None:
    tbl_pr = table._tbl.tblPr
    borders = tbl_pr.find(qn("w:tblBorders"))
    if borders is None:
        borders = OxmlElement("w:tblBorders")
        tbl_pr.append(borders)
    for edge in ("top", "left", "bottom", "right", "insideH", "insideV"):
        node = borders.find(qn(f"w:{edge}"))
        if node is None:
            node = OxmlElement(f"w:{edge}")
            borders.append(node)
        node.set(qn("w:val"), "single")
        node.set(qn("w:sz"), str(size))
        node.set(qn("w:color"), color)


def style_table(table, widths_dxa: Sequence[int], header_fill: str = LIGHT_GRAY, font_size: float = 9.5) -> None:
    set_table_geometry(table, widths_dxa)
    set_table_borders(table)
    for row_index, row in enumerate(table.rows):
        for cell in row.cells:
            cell.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER
            if row_index == 0:
                set_cell_shading(cell, header_fill)
            for paragraph in cell.paragraphs:
                paragraph.paragraph_format.space_before = Pt(0)
                paragraph.paragraph_format.space_after = Pt(0)
                paragraph.paragraph_format.line_spacing = 1.08
                for run in paragraph.runs:
                    set_run_font(run, font_size, INK, bold=(row_index == 0))
    set_repeat_table_header(table.rows[0])


def add_table(doc: Document, headers: Sequence[str], rows: Sequence[Sequence[str]], widths_dxa: Sequence[int], header_fill: str = LIGHT_GRAY) -> None:
    table = doc.add_table(rows=1, cols=len(headers))
    for idx, text in enumerate(headers):
        table.rows[0].cells[idx].text = text
    for row_data in rows:
        cells = table.add_row().cells
        for idx, value in enumerate(row_data):
            cells[idx].text = value
    style_table(table, widths_dxa, header_fill)
    after = doc.add_paragraph()
    after.paragraph_format.space_after = Pt(2)


def add_callout(doc: Document, label: str, text: str, fill: str = LIGHT_BLUE, accent: str = BLUE) -> None:
    # Use a bordered paragraph rather than a one-cell layout table so screen
    # readers do not announce the callout as tabular data.
    p = doc.add_paragraph()
    p.paragraph_format.left_indent = Inches(0.08)
    p.paragraph_format.right_indent = Inches(0.08)
    p.paragraph_format.space_before = Pt(6)
    p.paragraph_format.space_after = Pt(8)
    p.paragraph_format.line_spacing = 1.08
    p_pr = p._p.get_or_add_pPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:fill"), fill)
    p_pr.append(shd)
    p_bdr = OxmlElement("w:pBdr")
    for edge in ("top", "left", "bottom", "right"):
        border = OxmlElement(f"w:{edge}")
        border.set(qn("w:val"), "single")
        border.set(qn("w:sz"), "8")
        border.set(qn("w:space"), "5")
        border.set(qn("w:color"), accent)
        p_bdr.append(border)
    p_pr.append(p_bdr)
    r1 = p.add_run(f"{label}  ")
    set_run_font(r1, 10.5, accent, True)
    r2 = p.add_run(text)
    set_run_font(r2, 10.5, INK, False)


def add_paragraph(doc: Document, text: str, bold_lead: str | None = None, align=None, after: float = 6) -> None:
    p = doc.add_paragraph()
    p.paragraph_format.space_after = Pt(after)
    if align is not None:
        p.alignment = align
    if bold_lead and text.startswith(bold_lead):
        lead = p.add_run(bold_lead)
        set_run_font(lead, bold=True, color=INK)
        rest = p.add_run(text[len(bold_lead):])
        set_run_font(rest, color=INK)
    else:
        run = p.add_run(text)
        set_run_font(run, color=INK)


def add_bullet_list(doc: Document, items: Iterable[str]) -> None:
    for item in items:
        p = doc.add_paragraph(style="List Bullet")
        p.paragraph_format.left_indent = Inches(0.5)
        p.paragraph_format.first_line_indent = Inches(-0.25)
        p.paragraph_format.space_after = Pt(5)
        p.paragraph_format.line_spacing = 1.10
        run = p.add_run(item)
        set_run_font(run, color=INK)


def add_numbered_list(doc: Document, items: Iterable[str]) -> None:
    for item in items:
        p = doc.add_paragraph(style="List Number")
        p.paragraph_format.left_indent = Inches(0.5)
        p.paragraph_format.first_line_indent = Inches(-0.25)
        p.paragraph_format.space_after = Pt(5)
        p.paragraph_format.line_spacing = 1.10
        run = p.add_run(item)
        set_run_font(run, color=INK)


def add_picture(doc: Document, path: Path, width: float, alt: str, caption: str | None = None) -> None:
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_before = Pt(4)
    p.paragraph_format.space_after = Pt(2)
    run = p.add_run()
    run.add_picture(str(path), width=Inches(width))
    for doc_pr in run._element.findall(".//" + qn("wp:docPr")):
        doc_pr.set("descr", alt)
        doc_pr.set("title", alt)
    if caption:
        cap = doc.add_paragraph(caption, style="Caption")
        cap.alignment = WD_ALIGN_PARAGRAPH.CENTER


def add_page_number(paragraph) -> None:
    paragraph.alignment = WD_ALIGN_PARAGRAPH.RIGHT
    run = paragraph.add_run("第 ")
    set_run_font(run, 9, MUTED)
    fld_char1 = OxmlElement("w:fldChar")
    fld_char1.set(qn("w:fldCharType"), "begin")
    instr = OxmlElement("w:instrText")
    instr.set(qn("xml:space"), "preserve")
    instr.text = " PAGE "
    fld_char2 = OxmlElement("w:fldChar")
    fld_char2.set(qn("w:fldCharType"), "end")
    run._r.extend([fld_char1, instr, fld_char2])
    tail = paragraph.add_run(" 页")
    set_run_font(tail, 9, MUTED)


def configure_page(doc: Document) -> None:
    section = doc.sections[0]
    section.page_width = Inches(8.5)
    section.page_height = Inches(11)
    section.top_margin = Inches(1)
    section.bottom_margin = Inches(1)
    section.left_margin = Inches(1)
    section.right_margin = Inches(1)
    section.header_distance = Inches(0.492)
    section.footer_distance = Inches(0.492)
    section.different_first_page_header_footer = True

    header = section.header
    p = header.paragraphs[0]
    p.alignment = WD_ALIGN_PARAGRAPH.LEFT
    r = p.add_run("医疗沟通 Agent｜当前产品流程与跨端信息架构")
    set_run_font(r, 9, MUTED, False)
    footer = section.footer
    add_page_number(footer.paragraphs[0])


def add_cover(doc: Document) -> None:
    for _ in range(4):
        spacer = doc.add_paragraph()
        spacer.paragraph_format.space_after = Pt(12)
    kicker = doc.add_paragraph()
    kicker.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r = kicker.add_run("产品流程与跨端信息架构说明")
    set_run_font(r, 12, GOLD, True)
    kicker.paragraph_format.space_after = Pt(20)

    title = doc.add_paragraph()
    title.alignment = WD_ALIGN_PARAGRAPH.CENTER
    title.paragraph_format.space_after = Pt(10)
    r = title.add_run("医疗沟通 Agent")
    set_run_font(r, 30, NAVY, True)

    subtitle = doc.add_paragraph()
    subtitle.alignment = WD_ALIGN_PARAGRAPH.CENTER
    subtitle.paragraph_format.space_after = Pt(40)
    r = subtitle.add_run("当前产品流程、信息查看方式与网页／翻译机连接说明")
    set_run_font(r, 15, "35506C", False)

    add_callout(
        doc,
        "当前范围",
        "泰国牙科工程验证版；中／英／泰三语；RK3576 单屏设备；本地电脑暂时充当云端服务器。",
        LIGHT_BLUE,
        BLUE,
    )
    meta = doc.add_paragraph()
    meta.alignment = WD_ALIGN_PARAGRAPH.CENTER
    meta.paragraph_format.space_before = Pt(42)
    meta.paragraph_format.space_after = Pt(4)
    r = meta.add_run("版本 v1.1｜2026-07-23")
    set_run_font(r, 11, MUTED, True)
    meta2 = doc.add_paragraph()
    meta2.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r = meta2.add_run("产品、研发、门诊运营与试点培训共同使用")
    set_run_font(r, 10, MUTED, False, italic=True)
    doc.add_page_break()


def add_section_title(doc: Document, text: str, page_break_before: bool = False) -> None:
    heading = doc.add_heading(text, level=1)
    heading.paragraph_format.page_break_before = page_break_before


def build_document() -> None:
    architecture = ASSETS / "architecture.png"
    workflow = ASSETS / "workflow.png"
    patient_previsit_h5 = ASSETS / "patient-previsit-h5.png"
    postvisit = ASSETS / "postvisit-composite.png"
    web = ASSETS / "web-composite.png"
    build_architecture_diagram(architecture)
    build_workflow_diagram(workflow)
    build_patient_previsit_h5(patient_previsit_h5)
    build_postvisit_composite(postvisit)
    build_web_composite(web)

    doc = Document()
    configure_page(doc)
    configure_styles(doc)
    add_cover(doc)

    add_section_title(doc, "1. 产品概述")
    add_paragraph(
        doc,
        "当前产品是一个由患者手机、RK3576 翻译机、医生 Web、管理员 Web 和本地电脑服务组成的牙科跨语言沟通闭环。产品采用诊前、诊中、诊后三个独立阶段，并以同一个 Visit ID 关联患者信息、实时翻译记录和批准后的小结。",
    )
    add_callout(
        doc,
        "核心原则",
        "AI 负责信息整理、翻译和草稿生成；诊疗判断、费用确认和患者版内容发布始终由医生完成。",
        LIGHT_TEAL,
        TEAL,
    )
    add_table(
        doc,
        ["维度", "当前实现"],
        [
            ["试点场景", "泰国牙科门诊；后续可复用到美容医疗"],
            ["语言", "患者可使用中文或英文；医生侧泰语；界面支持中文／English／ไทย"],
            ["设备", "RK3576 主板、单屏显示器、外接麦克风；扬声器尚未连接"],
            ["服务", "本地电脑暂时承担 HTTP 业务服务与实时流式服务"],
            ["识别能力", "当前为工程验证模拟识别／翻译，不用于真实诊断或治疗决策"],
        ],
        [1900, 7460],
    )
    add_picture(doc, architecture, 6.1, "当前产品跨端连接架构图", "图 1｜当前产品跨端连接架构")

    add_section_title(doc, "2. 当前产品流程", page_break_before=True)
    add_paragraph(
        doc,
        "管理员先创建就诊；患者在诊前完成结构化信息和双重授权；医生在 RK 查看诊前信息并启动实时翻译；会话结束后系统生成草稿，只有医生在 Web 审核发布后，患者版小结才会在 RK 和患者手机出现。",
    )
    add_picture(doc, workflow, 6.5, "诊前诊中诊后十二步产品流程图", "图 2｜诊前、诊中、诊后完整产品流程")
    add_callout(
        doc,
        "两个强制门禁",
        "诊中开始前必须同时取得 AI 辅助授权和采音授权；诊后患者内容必须由医生批准后才能展示。",
        LIGHT_GOLD,
        GOLD,
    )
    add_section_title(doc, "3. 诊前：患者填写，医生查看", page_break_before=True)
    doc.add_heading("3.1 患者 H5 诊前填写", level=2)
    add_numbered_list(doc, [
        "患者使用手机扫描 RK 诊前页二维码，H5 通过患者专属令牌加载本次就诊。",
        "页面默认使用患者语言，也可切换中文、English 或ไทย。",
        "患者填写本次目标、症状、既往牙科操作、疾病史、过敏、用药、妊娠、麻醉和出血风险。",
        "患者选择希望牙医重点解释的费用、恢复期或替代方案，并分别确认 AI 辅助与采音授权。",
        "点击“提交诊前信息”后，H5 切换为已提交状态，RK 同步显示摘要和完整诊前信息入口。",
    ])
    add_picture(
        doc, patient_previsit_h5, 6.35,
        "患者诊前H5结构化问诊与双重授权页面原型",
        "图 3｜患者诊前 H5：信息填写、授权与提交",
    )
    add_callout(
        doc,
        "当前状态规则",
        "第一阶段提交后不提供患者自行编辑入口；如需纠正，患者在面诊时告知医生。只有 AI 辅助和采音均同意，RK 才允许进入诊中采音。",
        LIGHT_BLUE,
        BLUE,
    )
    doctor_previsit_heading = doc.add_heading("3.2 医生在翻译机查看的信息", level=2)
    doctor_previsit_heading.paragraph_format.page_break_before = True
    add_bullet_list(doc, [
        "默认摘要：本次目标、主要症状、过敏、当前用药、麻醉问题和出血风险。",
        "完整信息：点击“查看完整诊前信息”后，以只读方式查看患者全部结构化回答和授权状态。",
        "医生不能在翻译机覆盖患者原始回答；修改和临床记录整理在医生 Web 完成。",
        "双重授权不完整时，“开始诊中翻译”保持受限，麦克风不会启动。",
    ])
    add_picture(doc, EVIDENCE / "rk-previsit-details.png", 6.35, "RK诊前页面展开完整患者诊前信息", "图 4｜医生在 RK 诊前页查看完整患者信息")
    add_section_title(doc, "4. 诊中：实时翻译与沟通记录", page_break_before=True)
    add_paragraph(
        doc,
        "医生点击“开始诊中翻译”后，RK 自动进入“② 诊中”。诊中页不显示诊前二维码，避免患者登记操作与实时沟通混在同一工作区。",
    )
    add_table(
        doc,
        ["操作", "设备行为", "服务行为"],
        [
            ["点击“牙医说”", "使用同一麦克风采集医生语音", "泰语作为源语言，翻译为患者语言"],
            ["点击“患者说”", "使用同一麦克风采集患者语音", "患者语言作为源语言，翻译为泰语"],
            ["持续讲话", "显示采音状态和输入电平", "VAD 自动分句，返回临时／最终结果"],
            ["离开诊中页", "立即暂停采音", "会话连接保留；返回后需手动继续"],
            ["结束并生成小结", "停止采音并进入诊后页", "保存最终字幕并生成医生／患者草稿"],
        ],
        [1900, 3300, 4160],
        header_fill="E8F7F4",
    )
    add_picture(doc, EVIDENCE / "rk-three-stage-consultation.png", 6.35, "RK诊中实时翻译页面", "图 5｜独立的 RK 诊中实时翻译页面")
    add_callout(
        doc,
        "当前音频链路",
        "RK 麦克风 → 16 kHz PCM → USB ADB reverse 8765 → 本地流式服务 → 原文／译文／实体／TTS PCM → RK 屏幕。",
        LIGHT_TEAL,
        TEAL,
    )
    add_section_title(doc, "5. 诊后：医生审核后再向患者发布", page_break_before=True)
    add_paragraph(
        doc,
        "会话结束后，服务端自动形成医生版记录草稿和患者版小结草稿。两者用途不同：医生版用于内部临床记录；患者版用于解释本次讨论、下一步、费用、注意事项、危险信号和复诊安排。",
    )
    add_picture(doc, postvisit, 6.5, "医生批准前后RK诊后页面对比", "图 6｜患者版小结的人工批准门禁")
    add_table(
        doc,
        ["状态", "RK 诊后页", "患者手机"],
        [
            ["尚未结束", "显示“沟通尚未结束”", "仍显示诊前提交状态"],
            ["待医生确认", "只显示待审核状态；不显示草稿正文和二维码", "不显示小结"],
            ["医生已发布", "显示最新批准小结和患者二维码", "显示最新批准版本"],
            ["访问已撤销", "隐藏小结和二维码", "访问被拒绝"],
        ],
        [1800, 4100, 3460],
        header_fill="FFF5E7",
    )
    add_section_title(doc, "6. 医生和患者如何查看信息", page_break_before=True)
    add_table(
        doc,
        ["角色／入口", "可查看内容", "不可查看内容", "主要操作"],
        [
            ["患者／授权家属\n患者 H5", "本人诊前回答；最新批准患者小结；理解确认问题", "医生草稿；风险标签；历史版本；其他患者数据", "填写诊前信息；查看小结；提交 teach-back"],
            ["医生／牙医\nRK 诊前", "诊前摘要；完整结构化回答；授权状态", "医生历史病历和审计记录", "查看信息；展示二维码；开始诊中"],
            ["医生／牙医\nRK 诊中", "实时原文、译文、实体和最近对话", "患者访问令牌；未批准诊后草稿", "切换说话人；暂停；重说；结束"],
            ["医生／牙医\n医生 Web", "诊前信息；最终对话依据；实体；医生草稿；患者草稿", "其他患者就诊（无授权时）", "编辑；确认实体；确认费用；发布患者版"],
            ["门诊管理员\n管理员 Web", "就诊列表；患者／医生入口；就诊状态", "医生临床判断和草稿发布权", "创建就诊；生成入口；撤销患者访问"],
        ],
        [1650, 3000, 2600, 2110],
        header_fill="E8EEF5",
    )
    add_picture(doc, web, 6.5, "医生Web与患者H5的信息查看对比", "图 7｜医生 Web 与患者手机的可见信息差异")
    add_section_title(doc, "7. 不同网页与翻译机如何连接", page_break_before=True)
    doc.add_heading("7.1 当前访问入口", level=2)
    add_table(
        doc,
        ["入口", "示例地址", "连接对象", "用途"],
        [
            ["管理员 Web", "http://<电脑IP>:8780/", "浏览器 → HTTP 业务服务", "创建就诊、查看入口"],
            ["医生 Web", "http://<电脑IP>:8780/doctor.html?visitId=<ID>", "医生浏览器 → HTTP 业务服务", "审核、编辑、确认和发布"],
            ["患者 H5", "http://<电脑IP>:8780/patient.html?token=<令牌>", "患者手机 → 同一 Wi-Fi／局域网", "诊前填写和诊后查看"],
            ["RK 业务接口", "http://127.0.0.1:8780/api/device/...", "RK → USB ADB reverse 8780", "状态、安全投影和二维码"],
            ["RK 实时接口", "127.0.0.1:8765", "RK → USB ADB reverse 8765", "PCM 和流式会话事件"],
        ],
        [1550, 3150, 2200, 2460],
    )
    doc.add_heading("7.2 连接关系说明", level=2)
    add_bullet_list(doc, [
        "患者手机、医生电脑和管理员电脑通过同一 Wi-Fi／局域网访问电脑的 8780 端口。",
        "RK 不直接访问电脑局域网 IP；工程验证阶段通过 USB ADB reverse，把设备上的 127.0.0.1:8765／8780 映射到电脑对应端口。",
        "8765 负责实时音频与翻译事件；8780 负责网页、诊前／诊后状态、文件入口和二维码。",
        "所有端通过 Visit ID 关联一次就诊；患者 H5 另外使用不可猜测的专属令牌。",
        "USB 重新插拔后 ADB reverse 可能丢失，需要重新执行端口映射；现有安装脚本会自动恢复。",
    ])
    add_callout(
        doc,
        "当前网络示例",
        "电脑局域网地址为 192.168.31.207；实际部署时应使用当时电脑的局域网 IP，并确保测试手机在同一网络。",
        LIGHT_BLUE,
        BLUE,
    )
    add_section_title(doc, "8. 数据边界与安全门禁", page_break_before=True)
    add_table(
        doc,
        ["数据／动作", "保存与展示规则"],
        [
            ["原始录音", "不持久化；只在设备临时文件和内存中流转，停止后清理"],
            ["实时临时字幕", "仅用于界面反馈，不进入就诊记录"],
            ["最终字幕", "按说话人、语言、序号和 Visit ID 进入就诊记录"],
            ["患者原始诊前回答", "医生可在 RK 只读查看；患者可查看本人数据"],
            ["医生草稿／患者草稿", "仅医生 Web 可见；患者和 RK 诊后页不可见"],
            ["患者版批准内容", "医生发布后，RK 和患者 H5 只展示最新批准版本"],
            ["患者访问撤销", "隐藏 RK 小结与二维码，并拒绝患者 H5 访问"],
        ],
        [2300, 7060],
        header_fill="F2F4F7",
    )
    doc.add_heading("8.1 当前角色权限", level=2)
    add_bullet_list(doc, [
        "患者／授权家属：只访问本人诊前信息与最新批准患者版。",
        "医生／牙医：查看诊前信息、实时翻译结果和内部草稿，并拥有患者版发布权。",
        "门诊管理员：创建就诊和管理访问，但不代替医生批准患者版临床内容。",
    ])
    doc.add_heading("8.2 当前工程限制", level=2)
    add_bullet_list(doc, [
        "实时识别与翻译当前使用模拟 Provider，不能代表真实临床准确率。",
        "扬声器尚未连接；已经验证 TTS PCM 链路，但未验收真实发声、音量和防回灌。",
        "数据保存在电脑内存，服务重启后清空；真实试点需要数据库、鉴权、加密和审计。",
        "第一阶段不保存照片、不接收患者文件、不自动诊断、不直接写回 EMR。",
    ])
    add_callout(
        doc,
        "试点使用提示",
        "所有演示数据应为模拟或脱敏数据；患者版内容必须由医生核对并发布；网络或麦克风异常时应立即回到人工沟通流程。",
        "FDECEC",
        RED,
    )

    # Metadata and core properties.
    doc.core_properties.title = "医疗沟通 Agent 当前产品流程与跨端信息查看说明"
    doc.core_properties.subject = "RK3576 翻译机、医生 Web、患者 H5 与本地服务连接说明"
    doc.core_properties.author = "产品与研发团队"
    doc.core_properties.keywords = "医疗沟通, RK3576, 诊前, 诊中, 诊后, 跨端架构"

    doc.save(OUTPUT)
    print(OUTPUT)


if __name__ == "__main__":
    build_document()
