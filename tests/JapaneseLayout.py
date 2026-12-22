"""Run using the bundled Python interpreter."""
import runpy
from pathlib import Path

engine = runpy.run_path(str(Path(__file__).resolve().parents[1] / "dist/ScreenKo/engine.py"))
paragraphs = engine["paragraphs"]
rows = [((5, 0, 200, 15), "これは長い文で"),
        ((5, 24, 150, 39), "す。次の文。"),
        ((5, 60, 200, 75), "・ 質問 : 回答"),
        ((5, 99, 100, 114), "次の段落"),
        ((180, 120, 210, 135), "30")]
assert paragraphs(rows, "jpn") == "これは長い文です。次の文。\n・ 質問 : 回答\n次の段落"
assert paragraphs([], "jpn") == ""
assert paragraphs([((0,0,90,15),"The next"),((0,18,40,33),"line")], "eng") == "The next line"
assert paragraphs([((1,1,60,15),"前"),((80,2,100,15),"後")], "jpn") == "前 後"
assert engine["translate"]("", "jpn") == ""
breaks = []
lines = [((0, 0, 180, 20), "Where is the"), ((0, 25, 160, 45), "station?"),
         ((0, 50, 165, 70), "It is nearby."), ((0, 110, 150, 130), "New block.")]
assert paragraphs(lines, "eng", breaks) == "Where is the station?\nIt is nearby.\nNew block."
assert breaks == [2], breaks
print("Layout tests passed")
