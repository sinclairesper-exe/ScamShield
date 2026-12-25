"""ScamShield MuRIL v4: one predict() function = normalization + language detection + MuRIL + per-language
thresholds + narrow rules. Usage:
    from predict import ScamShieldV4
    clf = ScamShieldV4("/path/to/scamshield-muril-v4")   # folder with config.json, model.safetensors, v4_config.json
    clf.predict("कृपया अभी आया हुआ ओटीपी बताइए")
"""
import json, os
import torch
from transformers import AutoTokenizer, AutoModelForSequenceClassification
from pipeline import normalize, detect_language, RULES, SAFE_OVERRIDES

class ScamShieldV4:
    def __init__(self, model_dir, token=None, max_len=256):
        cfg_path = os.path.join(model_dir, "v4_config.json")
        if os.path.exists(cfg_path):
            self.cfg = json.load(open(cfg_path, encoding="utf-8"))
        else:  # loading from the HF Hub: fetch the config file next to the weights
            from huggingface_hub import hf_hub_download
            self.cfg = json.load(open(hf_hub_download(model_dir, "v4_config.json", token=token), encoding="utf-8"))
        self.tok = AutoTokenizer.from_pretrained(model_dir, token=token)
        self.model = AutoModelForSequenceClassification.from_pretrained(model_dir, token=token).eval()
        self.max_len = max_len

    def model_scores(self, texts, bs=32):
        out = []
        with torch.no_grad():
            for i in range(0, len(texts), bs):
                enc = self.tok([normalize(t) if self.cfg.get("normalize_model_input", False) else str(t) for t in texts[i:i+bs]], truncation=True, max_length=self.max_len, padding=True, return_tensors="pt")
                out += torch.softmax(self.model(**enc).logits, -1)[:, 1].tolist()
        return out

    def predict_many(self, texts):
        res = []
        for text, p in zip(texts, self.model_scores(list(texts))):
            lang = detect_language(text)
            thr = self.cfg["thresholds"][lang]
            fired = [n for n in self.cfg["rules"] if RULES[n](text)]
            safe = [n for n, fn in SAFE_OVERRIDES.items() if fn(text)]
            if safe and not fired:
                # Keep the raw model score for review, but do not treat the notice as a scam.
                score = min(p, max(thr - 0.01, 0.0))
                is_scam = False
            else:
                score = max(p, self.cfg["rule_score"]) if fired else p
                is_scam = bool(fired) or p >= thr
            res.append(dict(is_scam=is_scam, score=round(score, 4), model_score=round(p, 4), language=lang,
                            threshold=thr, rules_fired=fired, safe_override=safe,
                            label="scam" if is_scam else ("suspicious" if (not safe and p >= self.cfg.get("suspicious", 0.4)) else "normal")))
        return res

    def predict(self, text):
        return self.predict_many([text])[0]

_default = None
def predict(text, model_dir=None):
    """Module-level convenience: predict(text) -> dict."""
    global _default
    if _default is None:
        _default = ScamShieldV4(model_dir or os.path.dirname(os.path.abspath(__file__)))
    return _default.predict(text)
