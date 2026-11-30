#!/usr/bin/env python3
"""Generate the app's Material Symbols Outlined (500 / 0 / 24 / unfilled).

Usage: python update_material_icons.py font.ttf font.codepoints
Requires fonttools. Original font: google/material-design-icons (Apache-2.0).
"""

import json
import sys
from pathlib import Path
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen

ROOT = Path(__file__).resolve().parents[1]
CLASSIC = {
    "Add": "add",
    "Arrow": "chevron_right",
    "ArrowBack": "arrow_back",
    "AttachFile": "attach_file",
    "Check": "check",
    "CheckBox": "check_box",
    "CheckCircle": "check_circle",
    "Clock": "schedule",
    "Close": "close",
    "ContentCopy": "content_copy",
    "CreateNewFolder": "create_new_folder",
    "Delete": "delete",
    "EditNote": "edit_note",
    "Event": "event",
    "FileDownload": "download",
    "FolderOpen": "folder_open",
    "FormatAlignCenter": "format_align_center",
    "FormatAlignLeft": "format_align_left",
    "FormatAlignRight": "format_align_right",
    "FormatBold": "format_bold",
    "FormatIndentDecrease": "format_indent_decrease",
    "FormatIndentIncrease": "format_indent_increase",
    "FormatItalic": "format_italic",
    "FormatListBulleted": "format_list_bulleted",
    "FormatListNumbered": "format_list_numbered",
    "FormatUnderlined": "format_underlined",
    "GridView": "grid_view",
    "Home": "home",
    "Image": "image",
    "InsertDriveFile": "draft",
    "Link": "link",
    "List": "format_list_bulleted",
    "Mic": "mic",
    "MoreVert": "more_vert",
    "Notes": "notes",
    "Notifications": "notifications",
    "PictureAsPdf": "picture_as_pdf",
    "PushPin": "keep",
    "Redo": "redo",
    "Search": "search",
    "Settings": "settings",
    "Share": "share",
    "StickyNote2": "sticky_note_2",
    "StrikethroughS": "strikethrough_s",
    "Tune": "tune",
    "Undo": "undo",
    "ViewList": "view_list",
    "AlternateEmail": "alternate_email",
    "ArrowDownward": "arrow_downward",
    "ArrowUpward": "arrow_upward",
    "Callout": "lightbulb",
    "Checklist": "checklist",
    "Code": "code",
    "DragIndicator": "drag_indicator",
    "Duplicate": "library_add",
    "ExpandLess": "expand_less",
    "ExpandMore": "expand_more",
    "FormatClear": "format_clear",
    "FormatH1": "format_h1",
    "FormatH2": "format_h2",
    "FormatH3": "format_h3",
    "FormatQuote": "format_quote",
    "Highlight": "ink_highlighter",
    "HorizontalRule": "horizontal_rule",
    "KeyboardHide": "keyboard_hide",
    "Label": "sell",
    "Mood": "mood",
    "OpenInNew": "open_in_new",
    "SelectAll": "select_all",
    "SwapHoriz": "swap_horiz",
    "TextFields": "text_fields",
    "TextFormat": "text_format",
    "Toggle": "arrow_drop_down_circle",
}
font = instantiateVariableFont(
    TTFont(sys.argv[1]), {"FILL": 0, "GRAD": 0, "opsz": 24, "wght": 500}
)
codepoints = {
    name: int(value, 16)
    for name, value in (
        line.split() for line in Path(sys.argv[2]).read_text().splitlines()
    )
}
glyphs = font.getGlyphSet()
scale = 24 / font["head"].unitsPerEm
paths = {}
for name, symbol in sorted(CLASSIC.items()):
    glyph = font.getBestCmap()[codepoints[symbol]]
    pen = SVGPathPen(glyphs)
    glyphs[glyph].draw(TransformPen(pen, (scale, 0, 0, -scale, 0, 24)))
    paths[name] = pen.getCommands()
output = """package com.example.cleannotes.presentation.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Material Symbols Outlined: weight 500, grade 0, optical size 24, fill 0. */
object MindIcons {
"""
for name, path in paths.items():
    mirror = name in (
        "ArrowBack",
        "Arrow",
        "Undo",
        "Redo",
        "FormatIndentIncrease",
        "FormatIndentDecrease",
        "FormatAlignLeft",
        "FormatAlignRight",
        "ViewList",
        "FormatListBulleted",
        "List",
        "Notes",
        "StickyNote2",
        "InsertDriveFile",
        "Checklist",
        "OpenInNew",
    )
    output += (
        f"\tval {name}: ImageVector by lazy {{\n"
        "\t\tsymbol(\n"
        f'\t\t\t"{name}",\n'
        f"\t\t\t{json.dumps(path)},\n"
        f"\t\t\t{str(mirror).lower()}\n"
        "\t\t)\n"
        "\t}\n"
    )
output += """
\tprivate fun symbol(name: String, path: String, mirror: Boolean): ImageVector =
\t\tImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror)
\t\t\t.addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
\t\t\t.build()
}
"""
(
    ROOT
    / "app/src/main/java/com/example/cleannotes/presentation/ui/design/MindIcons.kt"
).write_text(output)
notification = f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24"><path android:fillColor="#FFFFFFFF" android:pathData="{paths["Notifications"]}"/></vector>\n'
(ROOT / "app/src/main/res/drawable/ic_notification.xml").write_text(notification)
print(f"Generated {len(paths)} symbols")
