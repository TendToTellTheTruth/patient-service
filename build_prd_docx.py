from __future__ import annotations

import math
import re
import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFont
from docx import Document
from docx.enum.section import WD_SECTION
from docx.enum.table import WD_CELL_VERTICAL_ALIGNMENT, WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_BREAK, WD_LINE_SPACING
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.opc.constants import RELATIONSHIP_TYPE as RT
from docx.shared import Inches, Pt, RGBColor, Twips


ROOT = Path("/Users/pp/AAA开发项目/patient service")
MD_PATH = ROOT / "美容与牙科门诊AI沟通Agent_PRD_v0.8_2026-07-22.md"
SECTION_12_PATH = ROOT / "section12_v08.md"
OUT_PATH = ROOT / "美容与牙科门诊AI沟通Agent_PRD_v0.8_2026-07-22.docx"
BRIEF_OUT_PATH = ROOT / "美容与牙科门诊AI沟通Agent_PRD_简略版_v0.8_2026-07-22.docx"
VERSION = "v0.8"
RAW_ASSET_DIR = Path("/tmp/prd_doc_assets")
ASSET_DIR = ROOT / ".docx_assets"

DOC_SKILL = Path(
    "/Users/pp/.codex/plugins/cache/openai-primary-runtime/documents/"
    "26.715.12143/skills/documents"
)
sys.path.insert(0, str(DOC_SKILL / "scripts"))
from table_geometry import apply_table_geometry, column_widths_from_weights  # noqa: E402


# standard_business_brief preset tokens
PAGE_WIDTH_DXA = 12240
PAGE_HEIGHT_DXA = 15840
CONTENT_WIDTH_DXA = 9360
TABLE_INDENT_DXA = 120
CELL_MARGINS_DXA = {"top": 80, "bottom": 80, "start": 120, "end": 120}
# Named font override for Chinese/Latin mixed content. LibreOffice on macOS
# renders Arial Unicode MS reliably; Calibri/PingFang split runs can lose CJK
# glyphs during headless PDF export.
BODY_FONT = "Arial Unicode MS"
EAST_ASIA_FONT = "Arial Unicode MS"
BODY_SIZE = 11
BLUE = "2E74B5"
DARK_BLUE = "1F4D78"
NAVY = "0B2545"
GRAY = "5F6B76"
LIGHT_GRAY = "F2F4F7"
BLUE_GRAY = "E8EEF5"
CALLOUT_FILL = "F4F6F9"
RISK_RED = "9B1C1C"
WHITE = "FFFFFF"
BLACK = "1A1C1F"

PNG_FONT = Path(
    "/System/Library/AssetsV2/com_apple_MobileAsset_Font8/"
    "86ba2c91f017a3749571a82f2c6d890ac7ffb2fb.asset/AssetData/PingFang.ttc"
)


def set_run_font(run, name=BODY_FONT, east_asia=EAST_ASIA_FONT, size=None,
                 color=None, bold=None, italic=None):
    run.font.name = name
    rpr = run._element.get_or_add_rPr()
    rfonts = rpr.rFonts
    if rfonts is None:
        rfonts = OxmlElement("w:rFonts")
        rpr.insert(0, rfonts)
    rfonts.set(qn("w:ascii"), name)
    rfonts.set(qn("w:hAnsi"), name)
    rfonts.set(qn("w:eastAsia"), east_asia)
    rfonts.set(qn("w:cs"), name)
    if size is not None:
        run.font.size = Pt(size)
    if color is not None:
        run.font.color.rgb = RGBColor.from_string(color)
    if bold is not None:
        run.bold = bold
    if italic is not None:
        run.italic = italic


def set_cell_shading(cell, fill):
    tc_pr = cell._tc.get_or_add_tcPr()
    shd = tc_pr.find(qn("w:shd"))
    if shd is None:
        shd = OxmlElement("w:shd")
        tc_pr.append(shd)
    shd.set(qn("w:fill"), fill)


def set_paragraph_shading(paragraph, fill):
    ppr = paragraph._p.get_or_add_pPr()
    shd = ppr.find(qn("w:shd"))
    if shd is None:
        shd = OxmlElement("w:shd")
        ppr.append(shd)
    shd.set(qn("w:fill"), fill)


def set_paragraph_left_border(paragraph, color=BLUE, size=18, space=8):
    ppr = paragraph._p.get_or_add_pPr()
    pbdr = ppr.find(qn("w:pBdr"))
    if pbdr is None:
        pbdr = OxmlElement("w:pBdr")
        ppr.append(pbdr)
    left = OxmlElement("w:left")
    left.set(qn("w:val"), "single")
    left.set(qn("w:sz"), str(size))
    left.set(qn("w:space"), str(space))
    left.set(qn("w:color"), color)
    pbdr.append(left)


def set_repeat_table_header(row):
    tr_pr = row._tr.get_or_add_trPr()
    header = OxmlElement("w:tblHeader")
    header.set(qn("w:val"), "true")
    tr_pr.append(header)


def keep_row_together(row):
    tr_pr = row._tr.get_or_add_trPr()
    cant_split = OxmlElement("w:cantSplit")
    tr_pr.append(cant_split)


def add_field(paragraph, instruction, display=""):
    run = paragraph.add_run()
    fld = OxmlElement("w:fldSimple")
    fld.set(qn("w:instr"), instruction)
    r = OxmlElement("w:r")
    t = OxmlElement("w:t")
    t.text = display
    r.append(t)
    fld.append(r)
    run._r.addnext(fld)
    return fld


def add_hyperlink(paragraph, text, url):
    rid = paragraph.part.relate_to(url, RT.HYPERLINK, is_external=True)
    hyperlink = OxmlElement("w:hyperlink")
    hyperlink.set(qn("r:id"), rid)
    run = OxmlElement("w:r")
    rpr = OxmlElement("w:rPr")
    color = OxmlElement("w:color")
    color.set(qn("w:val"), BLUE)
    underline = OxmlElement("w:u")
    underline.set(qn("w:val"), "single")
    rfonts = OxmlElement("w:rFonts")
    rfonts.set(qn("w:ascii"), BODY_FONT)
    rfonts.set(qn("w:hAnsi"), BODY_FONT)
    rfonts.set(qn("w:eastAsia"), EAST_ASIA_FONT)
    rfonts.set(qn("w:cs"), BODY_FONT)
    rpr.extend([rfonts, color, underline])
    run.append(rpr)
    text_el = OxmlElement("w:t")
    text_el.text = text
    run.append(text_el)
    hyperlink.append(run)
    paragraph._p.append(hyperlink)


INLINE_PATTERN = re.compile(r"(\*\*.+?\*\*|`.+?`|\[[^\]]+\]\([^)]+\))")


def add_inline(paragraph, text, *, size=None, color=BLACK, bold=False):
    cursor = 0
    for match in INLINE_PATTERN.finditer(text):
        if match.start() > cursor:
            run = paragraph.add_run(text[cursor:match.start()])
            set_run_font(run, size=size, color=color, bold=bold)
        token = match.group(0)
        if token.startswith("**"):
            run = paragraph.add_run(token[2:-2])
            set_run_font(run, size=size, color=color, bold=True)
        elif token.startswith("`"):
            run = paragraph.add_run(token[1:-1])
            set_run_font(run, name="Courier New", east_asia=EAST_ASIA_FONT,
                         size=(size or BODY_SIZE) - 0.5, color=DARK_BLUE)
            set_run_shading(run, "EEF3F8")
        else:
            lm = re.match(r"\[([^\]]+)\]\(([^)]+)\)", token)
            if lm:
                add_hyperlink(paragraph, lm.group(1), lm.group(2))
        cursor = match.end()
    if cursor < len(text):
        run = paragraph.add_run(text[cursor:])
        set_run_font(run, size=size, color=color, bold=bold)


def set_run_shading(run, fill):
    rpr = run._element.get_or_add_rPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:fill"), fill)
    rpr.append(shd)


def configure_styles(doc):
    styles = doc.styles

    normal = styles["Normal"]
    normal.font.name = BODY_FONT
    normal.font.size = Pt(BODY_SIZE)
    normal._element.rPr.rFonts.set(qn("w:ascii"), BODY_FONT)
    normal._element.rPr.rFonts.set(qn("w:hAnsi"), BODY_FONT)
    normal._element.rPr.rFonts.set(qn("w:eastAsia"), EAST_ASIA_FONT)
    normal._element.rPr.rFonts.set(qn("w:cs"), BODY_FONT)
    pf = normal.paragraph_format
    pf.space_before = Pt(0)
    pf.space_after = Pt(6)
    pf.line_spacing = 1.10
    pf.widow_control = True

    style_tokens = {
        "Heading 1": (16, BLUE, 16, 8),
        "Heading 2": (13, BLUE, 12, 6),
        "Heading 3": (12, DARK_BLUE, 8, 4),
    }
    for name, (size, color, before, after) in style_tokens.items():
        style = styles[name]
        style.font.name = BODY_FONT
        style.font.size = Pt(size)
        style.font.bold = True
        style.font.color.rgb = RGBColor.from_string(color)
        style._element.rPr.rFonts.set(qn("w:ascii"), BODY_FONT)
        style._element.rPr.rFonts.set(qn("w:hAnsi"), BODY_FONT)
        style._element.rPr.rFonts.set(qn("w:eastAsia"), EAST_ASIA_FONT)
        style._element.rPr.rFonts.set(qn("w:cs"), BODY_FONT)
        style.paragraph_format.space_before = Pt(before)
        style.paragraph_format.space_after = Pt(after)
        style.paragraph_format.keep_with_next = True
        style.paragraph_format.keep_together = True
        style.paragraph_format.line_spacing = 1.05

    caption = styles["Caption"]
    caption.font.name = BODY_FONT
    caption.font.size = Pt(9)
    caption.font.italic = False
    caption.font.color.rgb = RGBColor.from_string(GRAY)
    caption._element.rPr.rFonts.set(qn("w:ascii"), BODY_FONT)
    caption._element.rPr.rFonts.set(qn("w:hAnsi"), BODY_FONT)
    caption._element.rPr.rFonts.set(qn("w:eastAsia"), EAST_ASIA_FONT)
    caption._element.rPr.rFonts.set(qn("w:cs"), BODY_FONT)
    caption.paragraph_format.alignment = WD_ALIGN_PARAGRAPH.CENTER
    caption.paragraph_format.space_before = Pt(3)
    caption.paragraph_format.space_after = Pt(9)
    caption.paragraph_format.keep_with_next = False


def setup_page(doc):
    section = doc.sections[0]
    section.page_width = Twips(PAGE_WIDTH_DXA)
    section.page_height = Twips(PAGE_HEIGHT_DXA)
    section.top_margin = Inches(1)
    section.bottom_margin = Inches(1)
    section.left_margin = Inches(1)
    section.right_margin = Inches(1)
    section.header_distance = Inches(0.492)
    section.footer_distance = Inches(0.492)
    section.different_first_page_header_footer = True
    return section


def set_header_footer(section, concise=False):
    header = section.header
    hp = header.paragraphs[0]
    hp.alignment = WD_ALIGN_PARAGRAPH.LEFT
    hp.paragraph_format.space_after = Pt(2)
    r = hp.add_run("CLINIC COMMUNICATION COPILOT  |  PRODUCT REQUIREMENTS")
    set_run_font(r, size=8.5, color=GRAY, bold=True)
    ppr = hp._p.get_or_add_pPr()
    pbdr = OxmlElement("w:pBdr")
    bottom = OxmlElement("w:bottom")
    bottom.set(qn("w:val"), "single")
    bottom.set(qn("w:sz"), "4")
    bottom.set(qn("w:space"), "4")
    bottom.set(qn("w:color"), "D7DBE2")
    pbdr.append(bottom)
    ppr.append(pbdr)

    footer = section.footer
    fp = footer.paragraphs[0]
    fp.alignment = WD_ALIGN_PARAGRAPH.RIGHT
    fp.paragraph_format.space_before = Pt(3)
    edition = "简略版" if concise else "完整版"
    r = fp.add_run(f"内部评审稿  ·  {VERSION} {edition}  ·  ")
    set_run_font(r, size=8.5, color=GRAY)
    add_field(fp, "PAGE", "1")
    r2 = fp.add_run(" / ")
    set_run_font(r2, size=8.5, color=GRAY)
    add_field(fp, "NUMPAGES", "1")


def add_cover(doc, concise=False):
    p = doc.add_paragraph()
    p.paragraph_format.space_before = Pt(30)
    p.paragraph_format.space_after = Pt(8)
    r = p.add_run("产品需求文档  /  PRODUCT REQUIREMENTS DOCUMENT")
    set_run_font(r, size=10, color=BLUE, bold=True)

    p = doc.add_paragraph()
    p.paragraph_format.space_after = Pt(6)
    r = p.add_run("美容与牙科门诊 AI 沟通 Agent")
    set_run_font(r, size=28, color=NAVY, bold=True)

    p = doc.add_paragraph()
    p.paragraph_format.space_after = Pt(22)
    subtitle = "RK3576 翻译机集成 MVP · 诊前与诊中语音 Agent 简版" if concise else "RK3576 翻译机集成 MVP 与受控试点方案"
    r = p.add_run(subtitle)
    set_run_font(r, size=15, color=GRAY)

    metadata = [
        ("版本", f"{VERSION}（{'诊前与诊中语音 Agent 简略版' if concise else '三角色与 P0 范围收敛版'}）"),
        ("日期", "2026-07-22"),
        ("状态", "评审稿"),
        ("产品代号", "Clinic Communication Copilot（暂定）"),
        ("首阶段市场", "泰国 · 1 家门诊 · 2—5 台设备"),
        ("首阶段专业", "持牌美容医疗门诊、持牌牙科门诊"),
    ]
    for label, value in metadata:
        p = doc.add_paragraph()
        p.paragraph_format.space_before = Pt(0)
        p.paragraph_format.space_after = Pt(3)
        p.paragraph_format.line_spacing = 1.0
        r1 = p.add_run(f"{label}：")
        set_run_font(r1, size=10.5, color=GRAY, bold=True)
        r2 = p.add_run(value)
        set_run_font(r2, size=10.5, color=BLACK)

    p = doc.add_paragraph()
    p.paragraph_format.space_before = Pt(22)
    p.paragraph_format.space_after = Pt(6)
    set_paragraph_shading(p, BLUE_GRAY)
    set_paragraph_left_border(p, BLUE, size=20, space=10)
    r = p.add_run("核心定位\n")
    set_run_font(r, size=10, color=BLUE, bold=True)
    r = p.add_run(
        "复用现有持续流式翻译链路，以 RK3576 双屏翻译机作为诊室主终端，连接患者 H5、"
        "医生 Web 和泰国区域云，完成诊前采集、诊中翻译、人工审核与患者文件交付。"
    )
    set_run_font(r, size=12, color=NAVY, bold=True)

    p = doc.add_paragraph()
    p.paragraph_format.space_before = Pt(18)
    p.paragraph_format.space_after = Pt(0)
    r = p.add_run(
        "产品边界：沟通、翻译、文书与诊后服务辅助；不提供自主诊断、治疗推荐、自动处方或正式知情同意。"
    )
    set_run_font(r, size=10, color=RISK_RED, bold=True)


def add_navigation(doc, headings, concise=False):
    doc.add_page_break()
    h = doc.add_paragraph(style="Heading 1")
    h.add_run("文档导航")
    intro = doc.add_paragraph()
    add_inline(intro, "本页列出 PRD 的主要评审章节；Word 导航窗格可按标题层级快速跳转。")
    for title in headings:
        p = doc.add_paragraph()
        p.paragraph_format.left_indent = Inches(0.18)
        p.paragraph_format.space_after = Pt(2)
        r = p.add_run(title)
        set_run_font(r, size=9.5, color=DARK_BLUE)
    callout = doc.add_paragraph()
    callout.paragraph_format.space_before = Pt(10)
    set_paragraph_shading(callout, CALLOUT_FILL)
    set_paragraph_left_border(callout, BLUE)
    navigation_note = (
        "本简略版仅保留产品概述、目标与非目标、三类角色权限、核心用户旅程、信息架构与核心页面，以及 P0 详细功能与验收标准。"
        if concise
        else "评审优先级：首先确认第 4、5、8、9、12、16、17、18、21 节，分别对应范围、试点策略、功能优先级、验收标准、产品架构与跨端原型、试点门槛、实施计划、上线清单和待决策事项。"
    )
    add_inline(callout, navigation_note, size=9.5)
    doc.add_page_break()


def create_numbering(doc, fmt, level_text, font=None):
    root = doc.part.numbering_part.element
    abstract_ids = [int(e.get(qn("w:abstractNumId"))) for e in root.findall(qn("w:abstractNum"))]
    num_ids = [int(e.get(qn("w:numId"))) for e in root.findall(qn("w:num"))]
    abstract_id = max(abstract_ids, default=0) + 1
    num_id = max(num_ids, default=0) + 1

    abstract = OxmlElement("w:abstractNum")
    abstract.set(qn("w:abstractNumId"), str(abstract_id))
    multi = OxmlElement("w:multiLevelType")
    multi.set(qn("w:val"), "singleLevel")
    abstract.append(multi)
    lvl = OxmlElement("w:lvl")
    lvl.set(qn("w:ilvl"), "0")
    start = OxmlElement("w:start")
    start.set(qn("w:val"), "1")
    num_fmt = OxmlElement("w:numFmt")
    num_fmt.set(qn("w:val"), fmt)
    lvl_text_el = OxmlElement("w:lvlText")
    lvl_text_el.set(qn("w:val"), level_text)
    jc = OxmlElement("w:lvlJc")
    jc.set(qn("w:val"), "left")
    ppr = OxmlElement("w:pPr")
    tabs = OxmlElement("w:tabs")
    tab = OxmlElement("w:tab")
    tab.set(qn("w:val"), "num")
    tab.set(qn("w:pos"), "720")
    tabs.append(tab)
    ind = OxmlElement("w:ind")
    ind.set(qn("w:left"), "720")
    ind.set(qn("w:hanging"), "360")
    spacing = OxmlElement("w:spacing")
    spacing.set(qn("w:after"), "160")
    spacing.set(qn("w:line"), "280")
    spacing.set(qn("w:lineRule"), "auto")
    ppr.extend([tabs, ind, spacing])
    lvl.extend([start, num_fmt, lvl_text_el, jc, ppr])
    if font:
        rpr = OxmlElement("w:rPr")
        rfonts = OxmlElement("w:rFonts")
        rfonts.set(qn("w:ascii"), font)
        rfonts.set(qn("w:hAnsi"), font)
        rpr.append(rfonts)
        lvl.append(rpr)
    abstract.append(lvl)
    root.append(abstract)

    num = OxmlElement("w:num")
    num.set(qn("w:numId"), str(num_id))
    abstract_ref = OxmlElement("w:abstractNumId")
    abstract_ref.set(qn("w:val"), str(abstract_id))
    num.append(abstract_ref)
    root.append(num)
    return num_id


def add_numbered_paragraph(doc, text, kind, num_id):
    p = doc.add_paragraph()
    p.paragraph_format.space_after = Pt(8)
    p.paragraph_format.line_spacing = 1.167
    ppr = p._p.get_or_add_pPr()
    num_pr = OxmlElement("w:numPr")
    ilvl = OxmlElement("w:ilvl")
    ilvl.set(qn("w:val"), "0")
    num_id_el = OxmlElement("w:numId")
    num_id_el.set(qn("w:val"), str(num_id))
    num_pr.extend([ilvl, num_id_el])
    ppr.insert(0, num_pr)
    add_inline(p, text)
    return p


def add_checklist_paragraph(doc, text, checked=False):
    p = doc.add_paragraph()
    p.paragraph_format.left_indent = Inches(0.25)
    p.paragraph_format.first_line_indent = Inches(-0.25)
    p.paragraph_format.space_after = Pt(5)
    r = p.add_run("☒ " if checked else "☐ ")
    set_run_font(r, east_asia=EAST_ASIA_FONT, size=11, color=BLUE)
    add_inline(p, text)
    return p


def add_callout(doc, text, risk=False):
    p = doc.add_paragraph()
    p.paragraph_format.left_indent = Inches(0.05)
    p.paragraph_format.right_indent = Inches(0.05)
    p.paragraph_format.space_before = Pt(4)
    p.paragraph_format.space_after = Pt(8)
    set_paragraph_shading(p, "FFF4F0" if risk else CALLOUT_FILL)
    set_paragraph_left_border(p, RISK_RED if risk else BLUE)
    add_inline(p, text, color=BLACK)
    return p


def parse_table_row(line):
    s = line.strip().strip("|")
    return [cell.strip() for cell in re.split(r"(?<!\\)\|", s)]


def compute_table_widths(rows):
    col_count = len(rows[0])
    scores = []
    for col in range(col_count):
        lengths = []
        for row in rows:
            text = re.sub(r"\*\*|`", "", row[col])
            cjk = sum(1 for ch in text if ord(ch) > 255)
            lengths.append(cjk * 1.7 + (len(text) - cjk))
        max_len = max(lengths or [1])
        scores.append(max(1.0, min(5.5, math.sqrt(max_len + 2))))
    if col_count == 2 and scores[0] < scores[1]:
        scores[0] = max(scores[0], 1.5)
    return column_widths_from_weights(scores, CONTENT_WIDTH_DXA)


def add_markdown_table(doc, rows):
    if not rows:
        return
    table = doc.add_table(rows=len(rows), cols=len(rows[0]))
    table.style = "Table Grid"
    table.alignment = WD_TABLE_ALIGNMENT.LEFT
    widths = compute_table_widths(rows)
    for ridx, row in enumerate(rows):
        for cidx, value in enumerate(row):
            cell = table.cell(ridx, cidx)
            cell.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER
            p = cell.paragraphs[0]
            p.paragraph_format.space_before = Pt(0)
            p.paragraph_format.space_after = Pt(0)
            p.paragraph_format.line_spacing = 1.05
            if cidx > 0 and len(value) < 18 and len(rows[0][cidx]) < 12:
                p.alignment = WD_ALIGN_PARAGRAPH.CENTER
            add_inline(p, value, size=9, color=BLACK, bold=(ridx == 0))
            if ridx == 0:
                set_cell_shading(cell, LIGHT_GRAY)
        if ridx == 0:
            set_repeat_table_header(table.rows[ridx])
        keep_row_together(table.rows[ridx])
    apply_table_geometry(
        table,
        widths,
        table_width_dxa=CONTENT_WIDTH_DXA,
        indent_dxa=TABLE_INDENT_DXA,
        cell_margins_dxa=CELL_MARGINS_DXA,
    )
    spacer = doc.add_paragraph()
    spacer.paragraph_format.space_after = Pt(3)


def add_code_block(doc, lines):
    p = doc.add_paragraph()
    p.paragraph_format.left_indent = Inches(0.1)
    p.paragraph_format.right_indent = Inches(0.1)
    p.paragraph_format.space_before = Pt(3)
    p.paragraph_format.space_after = Pt(8)
    p.paragraph_format.line_spacing = 1.0
    set_paragraph_shading(p, "F7F8FA")
    r = p.add_run("\n".join(lines))
    set_run_font(r, name="Courier New", east_asia=EAST_ASIA_FONT, size=8.5, color=BLACK)


def set_picture_alt(inline_shape, title, description):
    doc_pr = inline_shape._inline.docPr
    doc_pr.set("title", title)
    doc_pr.set("descr", description)


def add_figure(doc, path, caption_text, figure_no, width=6.25):
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_before = Pt(5)
    p.paragraph_format.space_after = Pt(0)
    p.paragraph_format.keep_with_next = True
    run = p.add_run()
    shape = run.add_picture(str(path), width=Inches(width))
    set_picture_alt(shape, f"图 {figure_no}", caption_text)
    caption = doc.add_paragraph(style="Caption")
    caption.add_run(f"图 {figure_no}  {caption_text}")


def crop_prototype_images():
    ASSET_DIR.mkdir(exist_ok=True)
    for source in sorted(RAW_ASSET_DIR.glob("*.png")):
        img = Image.open(source).convert("RGB")
        gray = img.convert("L")
        mask = gray.point(lambda p: 255 if p < 247 else 0)
        bbox = mask.getbbox()
        if bbox is None:
            bbox = (0, 0, img.width, img.height)
        left = max(0, bbox[0] - 20)
        top = max(0, bbox[1] - 14)
        right = min(img.width, bbox[2] + 20)
        bottom = min(img.height, bbox[3] + 18)
        crop = img.crop((left, top, right, bottom))
        canvas = Image.new("RGB", (crop.width + 24, crop.height + 24), "white")
        canvas.paste(crop, (12, 12))
        canvas = canvas.resize((canvas.width * 2, canvas.height * 2), Image.Resampling.LANCZOS)
        out = ASSET_DIR / f"{source.stem}-crop.png"
        canvas.save(out, dpi=(200, 200), optimize=True)


def png_font(size, bold=False):
    if PNG_FONT.exists():
        return ImageFont.truetype(str(PNG_FONT), size=size, index=1 if bold else 0)
    return ImageFont.truetype("/System/Library/Fonts/Supplemental/Arial.ttf", size=size)


def ui_font(size, bold=False):
    return ImageFont.truetype(
        "/System/Library/Fonts/Supplemental/Arial Unicode.ttf",
        size=size,
    )


def wrap_ui_text(draw, text, font, max_width):
    lines = []
    current = ""
    for char in text:
        candidate = current + char
        if current and draw.textlength(candidate, font=font) > max_width:
            lines.append(current.rstrip())
            current = char.lstrip()
        else:
            current = candidate
    if current:
        lines.append(current.rstrip())
    return lines or [""]


def draw_ui_text(draw, xy, text, font, fill, max_width, spacing=6):
    lines = wrap_ui_text(draw, text, font, max_width)
    x, y = xy
    line_height = font.size + spacing
    for line in lines:
        draw.text((x, y), line, font=font, fill=fill)
        y += line_height
    return y


def draw_mic_icon(draw, center, color):
    cx, cy = center
    draw.rounded_rectangle((cx - 8, cy - 14, cx + 8, cy + 8), radius=8, outline=color, width=3)
    draw.arc((cx - 14, cy - 5, cx + 14, cy + 18), 0, 180, fill=color, width=3)
    draw.line((cx, cy + 18, cx, cy + 26), fill=color, width=3)
    draw.line((cx - 9, cy + 26, cx + 9, cy + 26), fill=color, width=3)


def generate_agent_prototype_images():
    RAW_ASSET_DIR.mkdir(exist_ok=True)
    navy = "#102A43"
    blue = "#2E74B5"
    pale_blue = "#EAF4FF"
    text = "#182026"
    muted = "#66727E"
    line = "#D9E1E8"
    surface = "#F5F7F9"
    green = "#21865A"
    red = "#B54732"
    warm = "#FFF1ED"

    def pill(draw, x, y, label, active=False, alert=False):
        font = ui_font(18, active)
        width = int(draw.textlength(label, font=font)) + 28
        fill = navy if active else warm if alert else "#FFFFFF"
        color = "#FFFFFF" if active else red if alert else muted
        outline = navy if active else red if alert else line
        draw.rounded_rectangle((x, y, x + width, y + 36), radius=8, fill=fill, outline=outline, width=2)
        draw.text((x + 14, y + 7), label, font=font, fill=color)
        return x + width + 10

    def button(draw, box, label, primary=False, destructive=False, mic=False):
        fill = blue if primary else warm if destructive else "#FFFFFF"
        color = "#FFFFFF" if primary else red if destructive else navy
        outline = blue if primary else red if destructive else line
        draw.rounded_rectangle(box, radius=8, fill=fill, outline=outline, width=2)
        x1, y1, x2, y2 = box
        font = ui_font(21, primary)
        icon_space = 34 if mic else 0
        tw = draw.textlength(label, font=font)
        tx = x1 + ((x2 - x1) - tw + icon_space) / 2
        if mic:
            draw_mic_icon(draw, (tx - 18, (y1 + y2) / 2 - 2), color)
        draw.text((tx, y1 + 14), label, font=font, fill=color)

    def bubble(draw, y, role, primary, secondary="", self_side=False, alert=False):
        avatar_x = 1180 if self_side else 78
        bubble_x1, bubble_x2 = ((330, 1140) if self_side else (130, 950))
        pfont = ui_font(24)
        sfont = ui_font(19)
        role_font = ui_font(17, True)
        primary_lines = wrap_ui_text(draw, primary, pfont, bubble_x2 - bubble_x1 - 44)
        secondary_lines = wrap_ui_text(draw, secondary, sfont, bubble_x2 - bubble_x1 - 44) if secondary else []
        height = 52 + len(primary_lines) * 32 + (14 + len(secondary_lines) * 26 if secondary_lines else 0)
        fill = warm if alert else pale_blue if self_side else surface
        outline = red if alert else line
        draw.rounded_rectangle((bubble_x1, y, bubble_x2, y + height), radius=8, fill=fill, outline=outline, width=2)
        draw.ellipse((avatar_x - 26, y + 4, avatar_x + 26, y + 56), fill=navy if role == "医生" else blue if role == "Agent" else "#46647F")
        avatar_label = "医" if role == "医生" else "A" if role == "Agent" else "患"
        afont = ui_font(22, True)
        aw = draw.textlength(avatar_label, font=afont)
        draw.text((avatar_x - aw / 2, y + 17), avatar_label, font=afont, fill="#FFFFFF")
        draw.text((bubble_x1 + 22, y + 15), role, font=role_font, fill=red if alert else muted)
        ty = y + 45
        for line_text in primary_lines:
            draw.text((bubble_x1 + 22, ty), line_text, font=pfont, fill=text)
            ty += 32
        if secondary_lines:
            draw.line((bubble_x1 + 22, ty + 2, bubble_x2 - 22, ty + 2), fill=line, width=2)
            ty += 12
            for line_text in secondary_lines:
                draw.text((bubble_x1 + 22, ty), line_text, font=sfont, fill=muted)
                ty += 26
        return y + height + 14

    def base_screen(surface_name, step, step_total, status, status_color=green):
        img = Image.new("RGB", (1280, 800), "white")
        draw = ImageDraw.Draw(img)
        x = 26
        for label in ("翻译机·医生屏", "翻译机·患者屏", "医生 Web", "患者 H5"):
            x = pill(draw, x, 22, label, active=(label == surface_name))
        for index in range(1, step_total + 1):
            sx = 1020 + (index - 1) * 38
            draw.ellipse((sx, 25, sx + 28, 53), fill=navy if index == step else "#FFFFFF", outline=line, width=2)
            nfont = ui_font(16, index == step)
            label = str(index)
            color = "#FFFFFF" if index == step else muted
            draw.text((sx + 9, 29), label, font=nfont, fill=color)
        draw.line((26, 72, 1254, 72), fill=line, width=2)
        draw.text((32, 92), surface_name.replace("翻译机·", "翻译机 · ") + " · 诊室 03", font=ui_font(20, True), fill=navy)
        status_font = ui_font(18)
        status_width = draw.textlength(status, font=status_font)
        status_x = 1228 - status_width
        draw.ellipse((status_x - 24, 99, status_x - 12, 111), fill=status_color)
        draw.text((status_x, 92), status, font=status_font, fill=muted)
        draw.line((26, 132, 1254, 132), fill=line, width=2)
        return img, draw

    def title_block(draw, title, subtitle, chips):
        draw.text((56, 154), title, font=ui_font(34, True), fill=navy)
        draw.text((56, 202), subtitle, font=ui_font(20), fill=muted)
        x = 56
        for label, alert in chips:
            x = pill(draw, x, 238, label, alert=alert)

    def voice_bar(draw, label, detail, secondary=""):
        draw.line((38, 684, 1242, 684), fill=line, width=2)
        for i, h in enumerate((10, 22, 34, 22, 10)):
            x = 66 + i * 9
            draw.rounded_rectangle((x, 729 - h / 2, x + 4, 729 + h / 2), radius=2, fill=blue)
        draw.text((132, 705), detail, font=ui_font(21, True), fill=text)
        draw.text((132, 740), "松开即发送，可随时停止", font=ui_font(17), fill=muted)
        if secondary:
            button(draw, (790, 704, 930, 762), secondary)
        button(draw, (946, 704, 1226, 762), label, primary=True, mic=True)

    specs = [
        ("v05-00-doctor-pair.png", "翻译机·医生屏", 1, 7, "泰国区域云 · 已加密", "准备开始本次沟通", "Agent 已完成患者、语言和设备核对。", [("ANON-4281", False), ("医生 ไทย · 患者 中文", False), ("牙科", False)], [("Agent", "配对码 482 716 已匹配。双屏、双麦克风和扬声器均正常。", "就诊 VIS-TH-260722-031 · 诊室 03", False, False)], "确认并开始"),
        ("v05-01-doctor-live-dental.png", "翻译机·医生屏", 2, 7, "持续流式 · 正在翻译", "与患者沟通", "Agent 自动识别说话人并实时翻译。", [("牙科", False), ("中文 → ไทย", False), ("TTS 已开启", False)], [("患者", "ฉันเคยแพ้ เพนิซิลลิน ตอนเด็ก", "我小时候对青霉素有过敏反应。", False, False), ("Agent", "检测到高风险信息：Penicillin 过敏。已加入待确认。", "", False, True), ("医生", "วันนี้จะตรวจฟันซี่ 26 ก่อน ยังไม่ได้ตัดสินใจรักษา", "今天先检查 26 号牙，尚未决定治疗方案。", True, False)], "按住医生键说话"),
        ("v05-02-doctor-live-beauty.png", "翻译机·医生屏", 3, 7, "持续流式 · 正在翻译", "与患者沟通", "Agent 区分患者目标、风险顾虑和医生结论。", [("美容医疗", False), ("English → ไทย", False), ("TTS 已开启", False)], [("患者", "I want softer smile lines, but I am worried about swelling.", "希望鼻唇沟更柔和，但担心肿胀。", False, False), ("Agent", "已记录：目标为鼻唇沟，顾虑为肿胀。方案仍未确认。", "", False, False), ("医生", "Today is a consultation. Product type and dose are not confirmed.", "วันนี้เป็นการปรึกษา ยังไม่ได้ยืนยันชนิดผลิตภัณฑ์หรือปริมาณ", True, False)], "按住医生键说话"),
        ("v08-01-doctor-diagnosis.png", "翻译机·医生屏", 4, 7, "持续流式 · 检查沟通中", "检查与诊断沟通", "Agent 只翻译医生已表达的检查发现，不生成诊断。", [("牙科", False), ("中文 → ไทย", False), ("医生结论待确认", True)], [("医生", "检查发现 26 号牙有龋坏，建议先拍 X 光后再确定治疗方案。", "ตรวจพบฟันซี่ 26 มีรอยผุ แนะนำเอกซเรย์ก่อนจึงจะยืนยันแผนการรักษา", True, False), ("患者", "那现在是不是需要马上治疗？", "ต้องรักษาทันทีไหมคะ", False, False), ("Agent", "已忠实翻译。治疗方案待医生确认，不自动生成诊断或建议。", "", False, True)], "按住医生键说话"),
        ("v05-03-doctor-confirm.png", "翻译机·医生屏", 5, 7, "会话已暂停 · 3 项待确认", "确认关键医疗信息", "Agent 每次只询问一项，可点击或直接语音回答。", [("1 / 3", False), ("来源：患者原句 · 14:36:18", False)], [("Agent", "患者表示小时候对 Penicillin 有过敏反应。是否确认记录为“药物过敏”？", "原始转写保持不变；未确认前不能发布患者小结。", False, True)], "按住回答"),
        ("v05-04-doctor-summary.png", "翻译机·医生屏", 6, 7, "医生 Web 已批准 · 患者小结 v2", "本次沟通已完成", "Agent 已收到最新批准的患者小结。", [("牙科", False), ("版本 v2", False)], [("Agent", "已确认：检查牙位 26；治疗方案尚未决定；本次费用 THB 800。", "下一步：完成 X 光后复诊。患者屏将显示本次专属二维码。", False, False)], "患者屏显示二维码"),
        ("v05-05-doctor-offline.png", "翻译机·医生屏", 7, 7, "连接中断 · 已降级", "当前无法继续翻译", "Agent 已停止新译文和 TTS，不会展示旧内容。", [("已暂停录音", True), ("本地缓冲 12 秒", False)], [("Agent", "网络连接已中断。请等待重连，或切换到人工沟通。", "原始音频不长期保存；恢复后先提示待同步范围。", False, True)], "重试连接"),
        ("v05-06-patient-consent.png", "翻译机·患者屏", 1, 3, "等待同意 · 尚未采音", "您好，我是本次沟通 Agent", "我会在医生和您之间进行实时翻译。", [("中文", False), ("原始录音不保存", False)], [("Agent", "是否同意使用 AI 翻译，并仅在本次就诊中实时处理语音？", "拒绝不会影响您获得正常医疗服务。", False, False)], "按住语音回答"),
        ("v05-07-patient-live.png", "翻译机·患者屏", 2, 3, "持续流式 · 正在翻译", "直接和医生说话", "Agent 会翻译并播放对方内容。", [("中文", False), ("自动播放译文", False), ("网络正常", False)], [("医生", "今天先检查 26 号牙，尚未决定治疗方案。", "วันนี้จะตรวจฟันซี่ 26 ก่อน ยังไม่ได้ตัดสินใจรักษา", False, False), ("患者", "我小时候对青霉素有过敏反应。", "ฉันเคยแพ้เพนิซิลลินตอนเด็ก", True, False), ("Agent", "已翻译给医生。需要补充症状或问题，可以继续说。", "", False, False)], "按住患者键说话"),
        ("v05-08-patient-qr.png", "翻译机·患者屏", 3, 3, "小结已批准 · 版本 2", "您的就诊小结已准备好", "医生已批准患者小结 v2。", [("泰文 + 中文", False), ("二次验证", False)], [("Agent", "请用手机扫描本次就诊二维码。验证出生日期和就诊验证码后，可查看小结并下载 PDF。", "二维码：VIS-TH-260722-031 · 可由门诊撤销并重新签发。", False, False)], "预览小结"),
    ]

    for filename, surface_name, step, step_total, status, title, subtitle, chips, messages, voice_label in specs:
        img, draw = base_screen(surface_name, step, step_total, status, red if "中断" in status else green)
        title_block(draw, title, subtitle, chips)
        y = 292
        for role, primary, secondary, self_side, alert in messages:
            y = bubble(draw, y, role, primary, secondary, self_side, alert)
        if filename == "v05-00-doctor-pair.png":
            button(draw, (920, 600, 1226, 660), "确认并开始", primary=True)
        elif filename == "v05-04-doctor-summary.png":
            button(draw, (846, 600, 1226, 660), voice_label, primary=True)
        elif filename == "v05-05-doctor-offline.png":
            button(draw, (736, 600, 930, 660), "人工沟通", destructive=True)
            button(draw, (946, 600, 1226, 660), voice_label, primary=True)
        elif filename == "v05-08-patient-qr.png":
            draw.rounded_rectangle((56, 560, 740, 646), radius=8, fill=pale_blue, outline=blue, width=2)
            draw.text((82, 578), "本次就诊二维码  VIS-TH-260722-031", font=ui_font(23, True), fill=navy)
            button(draw, (946, 590, 1226, 650), voice_label, primary=True)
        elif filename == "v05-03-doctor-confirm.png":
            button(draw, (732, 592, 894, 650), "确认", primary=True)
            button(draw, (908, 592, 1070, 650), "语音修改")
            voice_bar(draw, voice_label, "可说“确认”或说出修改内容")
        else:
            detail = "可以说“同意”或“不同意”" if filename == "v05-06-patient-consent.png" else "麦克风已就绪"
            voice_bar(draw, voice_label, detail, "停止" if "live" in filename else "")
        img.save(RAW_ASSET_DIR / filename, dpi=(160, 160), optimize=True)

    # Patient H5: pre-visit structured supplement with voice-first capture.
    img, draw = base_screen("患者 H5", 3, 5, "诊前补充 · 已保存草稿")
    draw.text((56, 154), "补充本次就诊信息", font=ui_font(34, True), fill=navy)
    draw.text((56, 202), "Agent 每次只询问一个问题。可说话、修改、跳过或选择“不知道”。", font=ui_font(20), fill=muted)
    x = 56
    for label in ("牙科", "中文", "3 / 5"):
        x = pill(draw, x, 238, label)
    draw.rounded_rectangle((56, 292, 1226, 360), radius=8, fill=pale_blue, outline=blue, width=2)
    draw.text((82, 310), "Agent：请补充您最关注的问题或不舒服的部位。", font=ui_font(23, True), fill=navy)
    draw.text((82, 336), "您可以直接说，例如“左上牙疼了三天”。", font=ui_font(18), fill=muted)
    fields = [
        ("主诉 / 症状时间", "左上牙疼 3 天", "已确认", green),
        ("药物过敏", "青霉素（患者自述）", "已确认", green),
        ("正在用药", "按住说话补充", "待补充", blue),
        ("其他关注事项", "可选择“不知道 / 不适用”", "可跳过", muted),
    ]
    y = 382
    for label, value, state, state_color in fields:
        draw.rounded_rectangle((56, y, 1226, y + 58), radius=8, fill="#FFFFFF", outline=line, width=2)
        draw.text((78, y + 17), label, font=ui_font(19), fill=muted)
        draw.text((340, y + 15), value, font=ui_font(22, True), fill=text)
        sw = draw.textlength(state, font=ui_font(18))
        draw.text((1184 - sw, y + 18), state, font=ui_font(18), fill=state_color)
        y += 68
    voice_bar(draw, "按住语音补充", "当前字段：正在用药", "跳过")
    img.save(RAW_ASSET_DIR / "v08-00-patient-previsit.png", dpi=(160, 160), optimize=True)


def rounded_node(draw, box, title, subtitle="", fill="#F4F7FA", outline="#D6DFE8",
                 title_color="#0B2545", subtitle_color="#5F6B76"):
    draw.rounded_rectangle(box, radius=18, fill=fill, outline=outline, width=3)
    x1, y1, x2, y2 = box
    f1 = png_font(31, True)
    f2 = png_font(23)
    bbox = draw.textbbox((0, 0), title, font=f1)
    tx = (x1 + x2 - (bbox[2] - bbox[0])) / 2
    ty = y1 + 30
    draw.text((tx, ty), title, font=f1, fill=title_color)
    if subtitle:
        bbox2 = draw.multiline_textbbox((0, 0), subtitle, font=f2, spacing=7, align="center")
        sx = (x1 + x2 - (bbox2[2] - bbox2[0])) / 2
        sy = y1 + 86
        draw.multiline_text((sx, sy), subtitle, font=f2, fill=subtitle_color, spacing=7, align="center")


def arrow(draw, start, end, color="#6C8195", width=5):
    draw.line([start, end], fill=color, width=width)
    angle = math.atan2(end[1] - start[1], end[0] - start[0])
    size = 16
    pts = [
        end,
        (end[0] - size * math.cos(angle - 0.55), end[1] - size * math.sin(angle - 0.55)),
        (end[0] - size * math.cos(angle + 0.55), end[1] - size * math.sin(angle + 0.55)),
    ]
    draw.polygon(pts, fill=color)


def generate_architecture_diagram():
    img = Image.new("RGB", (1900, 1000), "white")
    draw = ImageDraw.Draw(img)
    title_font = png_font(42, True)
    draw.text((70, 45), "RK3576 翻译机集成的端云总体架构", font=title_font, fill="#0B2545")
    rounded_node(draw, (70, 180, 450, 390), "患者 H5", "诊前问卷 / 分项同意\n诊后小结 / Teach-back")
    rounded_node(draw, (70, 445, 450, 655), "RK3576 翻译机", "采音 / 降噪 / VAD\n双语交互 / 安全缓冲", fill="#E8F3FF", outline="#2E74B5")
    rounded_node(draw, (70, 710, 450, 920), "医生与管理 Web", "审核 / 模板 / 权限\n设备 / 指标 / 事件")
    rounded_node(draw, (690, 330, 1210, 770), "门诊云服务", "会话编排与租户隔离\n人工审核闸门\n结构化记录与审计\n设备身份与 OTA", fill="#0B2545", outline="#0B2545", title_color="#FFFFFF")
    rounded_node(draw, (1450, 170, 1830, 360), "医疗 ASR / 翻译", "泰语 / 英语 / 日语\n流式转写与受控翻译")
    rounded_node(draw, (1450, 405, 1830, 595), "摘要与实体服务", "病历草稿 / 患者小结\n高风险实体确认")
    rounded_node(draw, (1450, 640, 1830, 830), "数据与审计", "租户数据 / 模板版本\n设备状态 / 安全事件")
    rounded_node(draw, (740, 820, 1160, 950), "RKNN 端侧轻量模型", "VAD / 音频质量 / 低风险任务", fill="#F2F4F7")
    for sy in (285, 550, 815):
        arrow(draw, (450, sy), (690, 550))
    for ey in (265, 500, 735):
        arrow(draw, (1210, 550), (1450, ey))
    arrow(draw, (950, 770), (950, 820))
    out = ASSET_DIR / "architecture.png"
    img.save(out, dpi=(200, 200), optimize=True)
    return out


def generate_workflow_diagram():
    img = Image.new("RGB", (1900, 1120), "white")
    draw = ImageDraw.Draw(img)
    title_font = png_font(42, True)
    lane_font = png_font(29, True)
    node_font = png_font(23, True)
    small_font = png_font(20)
    draw.text((70, 45), "诊前—诊中—诊后的跨端交互闭环", font=title_font, fill="#0B2545")
    lanes = [
        ("患者 H5", 165, "#F8FBFE"),
        ("RK3576 翻译机", 465, "#EDF6FF"),
        ("医生 / 门诊 Web", 765, "#F8FBFE"),
    ]
    for name, y, fill in lanes:
        draw.rounded_rectangle((60, y, 1840, y + 230), radius=18, fill=fill, outline="#D6DFE8", width=2)
        draw.text((85, y + 24), name, font=lane_font, fill="#1F4D78")

    def box(x, y, w, title, sub="", active=False):
        fill = "#0B2545" if active else "#FFFFFF"
        tc = "#FFFFFF" if active else "#0B2545"
        draw.rounded_rectangle((x, y, x + w, y + 116), radius=16, fill=fill, outline="#8EA5B8", width=2)
        tw = draw.textbbox((0, 0), title, font=node_font)
        draw.text((x + (w - (tw[2] - tw[0])) / 2, y + 22), title, font=node_font, fill=tc)
        if sub:
            sw = draw.textbbox((0, 0), sub, font=small_font)
            draw.text((x + (w - (sw[2] - sw[0])) / 2, y + 68), sub, font=small_font, fill="#DDE9F4" if active else "#5F6B76")

    # Patient lane
    xs = [300, 650, 1000, 1350]
    labels = [("选择语言", ""), ("分项同意", "AI / 录音 / 保存"), ("诊前问卷", "目标 / 病史 / 过敏"), ("查看小结", "Teach-back")]
    for i, (x, lab) in enumerate(zip(xs, labels)):
        box(x, 250, 260, lab[0], lab[1], active=(i == 1))
        if i < len(xs) - 1:
            arrow(draw, (x + 260, 308), (xs[i + 1], 308), width=4)

    # Device lane
    labels2 = [("身份核对", "患者 / 语言 / 模板"), ("实时翻译", "原文 / 译文"), ("关键项确认", "药物 / 金额 / 牙位"), ("安全降级", "弱网 / 断网")]
    for i, (x, lab) in enumerate(zip(xs, labels2)):
        box(x, 550, 260, lab[0], lab[1], active=(i == 1))
        if i < len(xs) - 1:
            arrow(draw, (x + 260, 608), (xs[i + 1], 608), width=4)

    # Doctor lane
    labels3 = [("诊前摘要", "患者原话可追溯"), ("病历审核", "接受 / 修改 / 驳回"), ("费用与患者版", "独立审批"), ("批准发送", "接收人 / 版本 / 审计")]
    for i, (x, lab) in enumerate(zip(xs, labels3)):
        box(x, 850, 260, lab[0], lab[1], active=(i == 2))
        if i < len(xs) - 1:
            arrow(draw, (x + 260, 908), (xs[i + 1], 908), width=4)
    # Cross-lane handoffs
    arrow(draw, (1430, 366), (1430, 550), color="#2E74B5")
    arrow(draw, (780, 666), (780, 850), color="#2E74B5")
    arrow(draw, (1480, 850), (1480, 366), color="#2E74B5")

    out = ASSET_DIR / "workflow.png"
    img.save(out, dpi=(200, 200), optimize=True)
    return out


def draw_centered_multiline(draw, box, text, font, fill="#0B2545", spacing=7):
    x1, y1, x2, y2 = box
    bbox = draw.multiline_textbbox((0, 0), text, font=font, spacing=spacing, align="center")
    x = x1 + ((x2 - x1) - (bbox[2] - bbox[0])) / 2
    y = y1 + ((y2 - y1) - (bbox[3] - bbox[1])) / 2
    draw.multiline_text((x, y), text, font=font, fill=fill, spacing=spacing, align="center")


def diagram_title(draw, text):
    draw.text((70, 42), text, font=png_font(42, True), fill="#0B2545")


def generate_v05_diagrams():
    ASSET_DIR.mkdir(exist_ok=True)
    diagrams = []

    # 1. Thailand-region deployment architecture.
    img = Image.new("RGB", (2200, 1180), "white")
    draw = ImageDraw.Draw(img)
    diagram_title(draw, "泰国试点：RK3576 双屏翻译机与区域云总体架构")
    rounded_node(draw, (70, 190, 470, 410), "患者 H5", "问卷 / 身份验证\n双语小结 / PDF")
    rounded_node(draw, (70, 480, 470, 730), "RK3576 双屏翻译机", "双方独立按键/麦克风\n医生屏 / 患者屏\n短时加密缓冲", fill="#E8F3FF", outline="#2E74B5")
    rounded_node(draw, (70, 800, 470, 1020), "医生 Web", "病历审核 / 患者发布\nPDF / JSON / 审计")
    rounded_node(draw, (690, 390, 1190, 790), "泰国区域 Clinic Cloud", "门诊业务 API\n审核与发布闸门\n文档版本与患者访问\n设备与审计", fill="#0B2545", outline="#0B2545", title_color="#FFFFFF", subtitle_color="#E8EEF5")
    rounded_node(draw, (1390, 160, 2110, 360), "实时流式网关", "设备认证 / 长连接 / 序号\n重连 / 去重 / 状态同步")
    rounded_node(draw, (1390, 425, 2110, 625), "现有 ASR / 大模型翻译 / TTS", "泰语↔中文 / 泰语↔英语\n原文 / 译文 / 合成语音")
    rounded_node(draw, (1390, 690, 2110, 890), "医疗实体与文书编排", "牙科 / 美容独立模板\n实体候选 / 病历 / 患者小结")
    rounded_node(draw, (1390, 955, 2110, 1115), "区域数据组件", "关系数据 / 缓存 / 对象存储 / 日志")
    for sy in (300, 605, 910):
        arrow(draw, (470, sy), (690, 590), width=5)
    arrow(draw, (1190, 500), (1390, 260), width=5)
    arrow(draw, (1390, 530), (1190, 560), width=5)
    arrow(draw, (1190, 650), (1390, 790), width=5)
    arrow(draw, (1750, 890), (1750, 955), width=5)
    path = ASSET_DIR / "v05-deployment.png"
    img.save(path, dpi=(200, 200), optimize=True)
    diagrams.append((path, "泰国区域公有云、双屏翻译机、医生 Web 与患者 H5 的总体部署"))

    # 2. Android device layers.
    img = Image.new("RGB", (2200, 1200), "white")
    draw = ImageDraw.Draw(img)
    diagram_title(draw, "RK3576 原生 Android 软件分层与双屏责任")
    layer_font = png_font(28, True)
    desc_font = png_font(22)
    layers = [
        ("双屏 UI", "Doctor Display：控制/泰文译文/实体\nPatient Display：患者语言/授权/二维码", "#E8F3FF"),
        ("Clinical Session State Machine", "配对 / 身份 / 同意 / 活动 / 暂停 / 降级 / 结束 / 锁屏", "#F4F7FA"),
        ("Audio Service", "双方独立按键与麦克风 / AEC / NS / AGC / VAD / TTS 防回灌", "#F4F7FA"),
        ("Secure Streaming Client", "现有持续流式长连接 / 序号 / 重连 / 去重 / 遥测", "#E8F3FF"),
        ("RKNN Runtime", "VAD / 音频质量 / 噪声分类等低风险模型", "#F4F7FA"),
        ("Device Agent + Encrypted Buffer", "设备证书 / 绑定 / 自检 / OTA / 远程擦除 / 短时加密缓冲", "#F4F7FA"),
        ("Android BSP / RK3576", "音频驱动 / 双显示 / 网络 / Secure Boot / 硬件安全", "#0B2545"),
    ]
    y = 145
    for idx, (name, desc, fill) in enumerate(layers):
        h = 125 if idx == 0 else 115
        box = (230, y, 1970, y + h)
        draw.rounded_rectangle(box, radius=16, fill=fill, outline="#AFC0CF", width=3)
        title_color = "#FFFFFF" if fill == "#0B2545" else "#0B2545"
        desc_color = "#E8EEF5" if fill == "#0B2545" else "#5F6B76"
        draw.text((270, y + 25), name, font=layer_font, fill=title_color)
        draw.multiline_text((850, y + 20), desc, font=desc_font, fill=desc_color, spacing=5)
        if idx < len(layers) - 1:
            arrow(draw, (1100, y + h), (1100, y + h + 28), color="#2E74B5", width=4)
        y += h + 30
    path = ASSET_DIR / "v05-android-layers.png"
    img.save(path, dpi=(200, 200), optimize=True)
    diagrams.append((path, "RK3576 原生 Android 双屏、会话、音频、流式通信与设备安全分层"))

    # 3. Streaming translation sequence.
    img = Image.new("RGB", (2200, 1200), "white")
    draw = ImageDraw.Draw(img)
    diagram_title(draw, "持续流式翻译：临时结果、最终结果与医疗业务分流")
    lane_font = png_font(25, True)
    event_font = png_font(20)
    lanes = [("医生键/患者键", 180), ("RK3576 App", 620), ("实时流式网关", 1060), ("现有 ASR/翻译/TTS", 1500), ("Clinic Cloud", 1940)]
    for name, x in lanes:
        draw_centered_multiline(draw, (x - 150, 120, x + 150, 210), name, lane_font)
        draw.line((x, 220, x, 1110), fill="#D6DFE8", width=3)
    events = [
        (180, 620, 285, "audio.chunk + speaker_role + sequence"),
        (620, 1060, 390, "加密长连接 / 重连令牌"),
        (1060, 1500, 495, "持续音频流"),
        (1500, 1060, 600, "transcript.partial / translation.partial"),
        (1060, 620, 705, "临时字幕与 TTS 状态：仅显示"),
        (1500, 1060, 810, "transcript.final / translation.final / tts"),
        (1060, 1940, 915, "最终结果：实体候选与文书输入"),
        (1940, 620, 1020, "entity.candidate / confirmation_state"),
    ]
    for sx, ex, ey, label in events:
        arrow(draw, (sx, ey), (ex, ey), color="#2E74B5" if sx < ex else "#6C8195", width=4)
        bbox = draw.textbbox((0, 0), label, font=event_font)
        draw.rectangle((min(sx, ex) + 15, ey - 34, min(sx, ex) + 25 + bbox[2], ey - 5), fill="white")
        draw.text((min(sx, ex) + 20, ey - 32), label, font=event_font, fill="#1F4D78")
    path = ASSET_DIR / "v05-stream-sequence.png"
    img.save(path, dpi=(200, 200), optimize=True)
    diagrams.append((path, "持续流式音频、临时字幕、最终字幕、TTS 与医疗实体事件的时序"))

    # 4. Human review and publish gates.
    img = Image.new("RGB", (2200, 1000), "white")
    draw = ImageDraw.Draw(img)
    diagram_title(draw, "从最终字幕到患者发布：两套独立人工审核闸门")
    xs = [60, 390, 720, 1050, 1380, 1710]
    labels = [
        ("最终字幕/译文", "带说话人和时间戳"),
        ("实体候选", "药物/金额/牙位/否定"),
        ("人工确认", "设备或医生 Web"),
        ("病历审核", "逐段接受/修改/驳回"),
        ("患者小结审核", "独立批准/冲突阻断"),
        ("不可变文件发布", "PDF/JSON/H5 最新版"),
    ]
    for idx, (x, (title, sub)) in enumerate(zip(xs, labels)):
        rounded_node(draw, (x, 300, x + 280, 550), title, sub, fill="#E8F3FF" if idx in (2, 3, 4) else "#F4F7FA", outline="#2E74B5" if idx in (2, 3, 4) else "#D6DFE8")
        if idx < len(xs) - 1:
            arrow(draw, (x + 280, 425), (xs[idx + 1], 425), width=5)
    draw.rounded_rectangle((710, 660, 1680, 865), radius=16, fill="#FFF4F0", outline="#9B1C1C", width=3)
    draw_centered_multiline(draw, (730, 680, 1660, 845), "阻断条件\n未确认高风险实体 / 方案或费用冲突 / 越权内容 / 未批准模板", png_font(27, True), fill="#9B1C1C")
    arrow(draw, (1215, 550), (1215, 660), color="#9B1C1C", width=5)
    path = ASSET_DIR / "v05-review-publish.png"
    img.save(path, dpi=(200, 200), optimize=True)
    diagrams.append((path, "最终字幕、医疗实体、病历审核、患者小结审批和文件发布闸门"))

    # 5. Patient file lifecycle and access.
    img = Image.new("RGB", (2200, 1020), "white")
    draw = ImageDraw.Draw(img)
    diagram_title(draw, "患者文件生命周期：长期访问授权与短期下载地址分离")
    nodes = [
        ((70, 260, 420, 490), "医生 Web 批准", "患者小结 v2"),
        ((520, 260, 870, 490), "不可变文件版本", "泰文 + 患者语言 PDF"),
        ((970, 260, 1320, 490), "泰国区域对象存储", "私有对象 / 文件元数据"),
        ((1420, 260, 1770, 490), "患者 H5", "最新批准版本"),
        ((1870, 260, 2160, 490), "短期签名下载", "验证后生成"),
    ]
    for idx, (box, title, sub) in enumerate(nodes):
        rounded_node(draw, box, title, sub, fill="#E8F3FF" if idx in (0, 3) else "#F4F7FA", outline="#2E74B5" if idx in (0, 3) else "#D6DFE8")
        if idx < len(nodes) - 1:
            arrow(draw, (box[2], 375), (nodes[idx + 1][0][0], 375), width=5)
    rounded_node(draw, (420, 690, 850, 925), "本次就诊专属二维码", "现场扫码\n不通过消息主动发送")
    rounded_node(draw, (950, 690, 1380, 925), "二次验证", "出生日期 + 就诊验证码")
    rounded_node(draw, (1480, 690, 1910, 925), "撤销 / 重签", "旧授权与下载地址立即失效", fill="#FFF4F0", outline="#9B1C1C")
    arrow(draw, (850, 807), (950, 807), width=5)
    arrow(draw, (1165, 690), (1595, 490), width=5)
    arrow(draw, (1480, 807), (1380, 807), color="#9B1C1C", width=5)
    path = ASSET_DIR / "v05-file-lifecycle.png"
    img.save(path, dpi=(200, 200), optimize=True)
    diagrams.append((path, "患者专属二维码、二次验证、不可变文件版本、撤销与短期下载地址"))

    return diagrams


FIGURE_SETS = {
    "A. 配对与持续流式翻译": [
        ("v05-00-doctor-pair-crop.png", "翻译机医生屏：Web 就诊配对与双屏自检"),
        ("v05-01-doctor-live-dental-crop.png", "翻译机医生屏：牙科泰中持续流式翻译"),
        ("v05-02-doctor-live-beauty-crop.png", "翻译机医生屏：美容医疗泰英持续流式翻译"),
        ("v08-01-doctor-diagnosis-crop.png", "翻译机医生屏：检查与诊断沟通的实时翻译，医生结论待确认"),
    ],
    "B. 实体确认、小结预览与降级": [
        ("v05-03-doctor-confirm-crop.png", "翻译机医生屏：高风险实体逐项确认与原句追溯"),
        ("v05-04-doctor-summary-crop.png", "翻译机医生屏：仅预览本次最新批准患者小结"),
        ("v05-05-doctor-offline-crop.png", "翻译机医生屏：断网后停止新译文并切换人工流程"),
    ],
    "翻译机患者屏": [
        ("v05-06-patient-consent-crop.png", "翻译机患者屏：AI 与实时语音处理分项同意"),
        ("v05-07-patient-live-crop.png", "翻译机患者屏：患者语言为主的实时翻译与 TTS 状态"),
        ("v05-08-patient-qr-crop.png", "翻译机患者屏：本次就诊专属二维码和二次验证提示"),
    ],
    "医生 Web": [
        ("v05-09-web-dental-crop.png", "医生 Web：牙科病历草稿与最终转写依据审核"),
        ("v05-10-web-beauty-crop.png", "医生 Web：美容医疗方案状态与越界内容阻断"),
        ("v05-11-web-files-crop.png", "医生 Web：病历 PDF、结构化 JSON、患者 PDF 与审计文件中心"),
    ],
    "患者 H5": [
        ("v08-00-patient-previsit-crop.png", "患者 H5：诊前结构化信息补充、语音回答与原话确认"),
        ("v05-12-h5-verify-crop.png", "患者 H5：出生日期与就诊验证码二次验证"),
        ("v05-13-h5-summary-crop.png", "患者 H5：泰文原文与患者语言双语小结"),
        ("v05-14-h5-version-crop.png", "患者 H5：查看最新批准版本与短期 PDF 下载"),
        ("v05-15-h5-revoked-crop.png", "患者 H5：访问撤销、下载失效与重新签发"),
    ],
}


def normalize_heading_for_figures(text):
    text = re.sub(r"^\d+(?:\.\d+)*\s*", "", text).strip()
    return text


def load_full_markdown():
    md_text = MD_PATH.read_text(encoding="utf-8")
    section_12 = SECTION_12_PATH.read_text(encoding="utf-8").strip()
    section_start = md_text.index("## 12.")
    section_end = md_text.index("## 13.", section_start)
    return md_text[:section_start] + section_12 + "\n\n" + md_text[section_end:]


def extract_section(md_text, section_number, next_section_number):
    start = md_text.index(f"## {section_number}.")
    end = md_text.index(f"## {next_section_number}.", start)
    return md_text[start:end].strip()


def renumber_section(block, old_number, new_number, new_title):
    lines = block.splitlines()
    lines[0] = f"## {new_number}. {new_title}"
    old_prefix = f"### {old_number}."
    new_prefix = f"### {new_number}."
    return "\n".join(
        new_prefix + line[len(old_prefix):] if line.startswith(old_prefix) else line
        for line in lines
    )


def build_brief_markdown(md_text):
    selections = [
        (2, 3, 1, "产品概述"),
        (4, 5, 2, "产品目标与非目标"),
        (6, 7, 3, "用户角色与权限"),
        (7, 8, 4, "核心用户旅程"),
        (12, 13, 5, "信息架构与核心页面"),
        (9, 10, 6, "详细功能需求与验收标准"),
    ]
    blocks = []
    for old_number, next_number, new_number, title in selections:
        block = extract_section(md_text, old_number, next_number)
        if old_number == 12:
            # The brief omits the implementation-level Android layer diagram.
            # Keep the remaining information-architecture subsections contiguous.
            subsection_start = block.index("### 12.4")
            subsection_end = block.index("### 12.5", subsection_start)
            block = block[:subsection_start] + block[subsection_end:]
        block = renumber_section(block, old_number, new_number, title)
        if old_number == 12:
            block = re.sub(
                r"^### 5\.(\d+)",
                lambda match: f"### 5.{int(match.group(1)) - 1}"
                if int(match.group(1)) >= 5 else match.group(0),
                block,
                flags=re.MULTILINE,
            )
        blocks.append(block)
    return "# 美容与牙科门诊 AI 沟通 Agent 产品需求文档（简略版）\n\n---\n\n" + "\n\n".join(blocks)


def build_docx(md_text, out_path, diagrams, concise=False):
    md_lines = md_text.splitlines()
    major_headings = [line[3:].strip() for line in md_lines if line.startswith("## ")]

    doc = Document()
    section = setup_page(doc)
    configure_styles(doc)
    set_header_footer(section, concise=concise)
    title_suffix = "（简略版）" if concise else ""
    doc.core_properties.title = f"美容与牙科门诊 AI 沟通 Agent 产品需求文档{title_suffix}"
    doc.core_properties.subject = "RK3576 翻译机集成 MVP 六章节评审简版" if concise else "RK3576 翻译机集成 MVP 与受控试点"
    doc.core_properties.author = ""
    doc.core_properties.keywords = "PRD, RK3576, 医疗翻译, 美容医疗, 牙科"

    settings = doc.settings._element
    update_fields = settings.find(qn("w:updateFields"))
    if update_fields is None:
        update_fields = OxmlElement("w:updateFields")
        settings.append(update_fields)
    update_fields.set(qn("w:val"), "true")

    add_cover(doc, concise=concise)
    add_navigation(doc, major_headings, concise=concise)

    # Start after the first thematic separator below front matter.
    start_index = next(i for i, line in enumerate(md_lines) if line.strip() == "---") + 1
    lines = md_lines[start_index:]

    page_break_sections = (
        {"5. 信息架构与核心页面", "6. 详细功能需求与验收标准"}
        if concise
        else {"18. 上线前验收清单", "附录 B：MVP 发布否决项"}
    )

    i = 0
    current_heading = ""
    figure_no = 1
    mermaid_index = 0
    active_list_kind = None
    active_list_num_id = None

    while i < len(lines):
        raw = lines[i]
        line = raw.rstrip()
        stripped = line.strip()

        if not stripped or stripped == "---":
            active_list_kind = None
            active_list_num_id = None
            i += 1
            continue

        heading_match = re.match(r"^(#{2,4})\s+(.+)$", stripped)
        if heading_match:
            hashes, title = heading_match.groups()
            level = len(hashes) - 1  # ## -> Heading 1
            p = doc.add_paragraph(style=f"Heading {min(level, 3)}")
            if title in page_break_sections and len(doc.paragraphs) > 0:
                # Apply the break to the heading itself.  A standalone break
                # paragraph can occupy the first line of the next page and,
                # together with keep-with-next, create a blank page.
                p.paragraph_format.page_break_before = True
            add_inline(p, title, color=BLUE if level < 3 else DARK_BLUE, bold=True)
            current_heading = normalize_heading_for_figures(title)
            active_list_kind = None
            active_list_num_id = None
            i += 1
            continue

        if stripped.startswith("```"):
            language = stripped[3:].strip()
            block = []
            i += 1
            while i < len(lines) and not lines[i].strip().startswith("```"):
                block.append(lines[i])
                i += 1
            i += 1  # closing fence
            if language == "mermaid":
                if mermaid_index < len(diagrams):
                    path, caption = diagrams[mermaid_index]
                    add_figure(doc, path, caption, figure_no)
                    figure_no += 1
                    mermaid_index += 1
                else:
                    add_code_block(doc, block)
            elif current_heading in FIGURE_SETS:
                for filename, caption in FIGURE_SETS[current_heading]:
                    add_figure(doc, ASSET_DIR / filename, caption, figure_no)
                    figure_no += 1
            else:
                add_code_block(doc, block)
            continue

        if stripped.startswith("|"):
            table_lines = []
            while i < len(lines) and lines[i].strip().startswith("|"):
                table_lines.append(lines[i].strip())
                i += 1
            rows = [parse_table_row(x) for x in table_lines]
            if len(rows) >= 2 and all(re.fullmatch(r":?-{3,}:?", c.replace(" ", "")) for c in rows[1]):
                rows.pop(1)
            if rows and all(len(row) == len(rows[0]) for row in rows):
                add_markdown_table(doc, rows)
            continue

        if stripped.startswith(">"):
            quote_lines = []
            while i < len(lines) and lines[i].strip().startswith(">"):
                quote_lines.append(lines[i].strip()[1:].strip())
                i += 1
            text = " ".join(quote_lines)
            add_callout(doc, text, risk=("不构成" in text or "不得" in text))
            continue

        checklist_match = re.match(r"^-\s+\[([ xX])\]\s+(.+)$", stripped)
        if checklist_match:
            add_checklist_paragraph(doc, checklist_match.group(2), checklist_match.group(1).lower() == "x")
            i += 1
            continue

        bullet_match = re.match(r"^-\s+(.+)$", stripped)
        number_match = re.match(r"^\d+\.\s+(.+)$", stripped)
        if bullet_match or number_match:
            kind = "bullet" if bullet_match else "number"
            text = (bullet_match or number_match).group(1)
            if active_list_kind != kind:
                active_list_kind = kind
                active_list_num_id = create_numbering(
                    doc,
                    "bullet" if kind == "bullet" else "decimal",
                    "•" if kind == "bullet" else "%1.",
                    font="Symbol" if kind == "bullet" else None,
                )
            add_numbered_paragraph(doc, text, kind, active_list_num_id)
            i += 1
            continue

        # Gather a normal paragraph until another block begins.
        paragraph_lines = [stripped]
        i += 1
        while i < len(lines):
            nxt = lines[i].strip()
            if (
                not nxt
                or nxt == "---"
                or nxt.startswith("#")
                or nxt.startswith("```")
                or nxt.startswith("|")
                or nxt.startswith(">")
                or re.match(r"^-\s+", nxt)
                or re.match(r"^\d+\.\s+", nxt)
            ):
                break
            paragraph_lines.append(nxt)
            i += 1
        p = doc.add_paragraph()
        text = " ".join(x.rstrip("  ") for x in paragraph_lines)
        add_inline(p, text)
        active_list_kind = None
        active_list_num_id = None

    expected_figures = md_text.count("```mermaid") + sum(len(items) for items in FIGURE_SETS.values())
    if len(doc.inline_shapes) != expected_figures:
        raise RuntimeError(
            f"Expected {expected_figures} figures, generated {len(doc.inline_shapes)}"
        )

    doc.save(out_path)
    print(out_path)


def build_all_docx():
    generate_agent_prototype_images()
    crop_prototype_images()
    diagrams = generate_v05_diagrams()
    full_markdown = load_full_markdown()
    brief_markdown = build_brief_markdown(full_markdown)
    brief_diagrams = [diagram for index, diagram in enumerate(diagrams) if index != 1]
    build_docx(brief_markdown, BRIEF_OUT_PATH, brief_diagrams, concise=True)


if __name__ == "__main__":
    build_all_docx()
