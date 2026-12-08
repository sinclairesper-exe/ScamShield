"""Train the scam-radar news model.

The training code lives in ml/news/ so it stays separate from the call and
message model (ml/train_model.py, ml/common.py). This file is the command the
MCP server still runs.
"""
import runpy
from pathlib import Path

runpy.run_path(str(Path(__file__).resolve().parent / "news" / "train.py"), run_name="__main__")
