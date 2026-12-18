// The checker on the page: loads the app's model file, scores what you type,
// and shows the red flags it found. Everything runs in this tab.
import { ScamModel, analyze } from './detector.js';

const $ = (id) => document.getElementById(id);
const msg = $('msg');
const fill = $('fill');
const scoreEl = $('score');
const pill = $('pill');
const line = $('verdict-line');
const lineHi = $('verdict-hi');
const flags = $('flags');
const heardBox = $('heard-box');
const heardText = $('heard-text');
const math = $('math');

const SAMPLES = {
  investment:
    "Sir, our SEBI certified expert gives guaranteed 15% returns every month. Only 3 plots left at half the market price, book today with a token amount. Join our Telegram VIP group for profit screenshots.",
  arrest:
    "This is Inspector Sharma from Cyber Crime Mumbai. Your parcel has drugs in it and a case has been registered against you. You are under digital arrest, do not disconnect the call and don't tell anyone. Transfer the money to this safe account for verification.",
  otp:
    "Bhai main bank se bol raha hoon, aapka account block ho jayega. Abhi jo OTP aaya hai woh bata do, 2 minute mein verify karna hai.",
  kyc:
    "नमस्ते, मैं बैंक से बोल रहा हूँ। आपका केवाईसी एक्सपायर हो गया है, अभी जो ओटीपी आया है वह बताइए वरना खाता बंद हो जाएगा।",
  task:
    "Work from home! Earn 5000 daily by rating hotels. Pay a small registration fee of Rs 500 to unlock your first premium task.",
  delivery:
    "Your parcel is out for delivery, please share the OTP with the delivery partner at your door.",
  friend:
    "Hey, are we still meeting at 7 for dinner? I'll book the table near the window.",
};

const WORDS = {
  HIGH: {
    colour: 'var(--high)',
    label: 'High',
    en: '<strong>Treat this as a scam.</strong> Do not pay, do not read out any code, and do not open a link in it. If you are already talking to them, hang up and call someone you trust.',
    hi: 'इसे ठगी मानकर चलें: पैसे न भेजें, कोई कोड न बताएँ, लिंक न खोलें।',
  },
  MEDIUM: {
    colour: 'var(--med)',
    label: 'Medium',
    en: '<strong>Be careful.</strong> Some of the signs of a scam are here. Check who really sent it before you reply, pay or tap anything.',
    hi: 'सावधान रहें — ठगी के कुछ संकेत इसमें हैं। जवाब देने से पहले भेजने वाले की जाँच करें।',
  },
  LOW: {
    colour: 'var(--low)',
    label: 'Low',
    en: '<strong>Looks normal.</strong> No scam signs that matter. A score is still only an opinion: if something feels wrong, check with the company yourself.',
    hi: 'कुछ गड़बड़ नहीं दिखता। फिर भी शक हो तो कंपनी से खुद पूछें।',
  },
};

let model = null;

function escapeHtml(s) {
  return s.replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
}

// Wrap in <mark> every phrase the rules matched, merging overlaps.
function highlight(text, heard) {
  const lower = text.toLowerCase();
  const spans = [];
  for (const h of heard) {
    if (!h) continue;
    const at = lower.indexOf(h.toLowerCase());
    if (at >= 0) spans.push([at, at + h.length]);
  }
  if (!spans.length) return escapeHtml(text);
  spans.sort((a, b) => a[0] - b[0]);
  const merged = [spans[0]];
  for (const [s, e] of spans.slice(1)) {
    const last = merged[merged.length - 1];
    if (s <= last[1]) last[1] = Math.max(last[1], e);
    else merged.push([s, e]);
  }
  let out = '';
  let at = 0;
  for (const [s, e] of merged) {
    out += escapeHtml(text.slice(at, s)) + '<mark>' + escapeHtml(text.slice(s, e)) + '</mark>';
    at = e;
  }
  return out + escapeHtml(text.slice(at));
}

function paint(result, text) {
  const words = WORDS[result.level];
  const panel = document.querySelector('.checker-body');
  panel.style.setProperty('--level-color', words.colour);
  fill.style.width = result.score + '%';
  scoreEl.textContent = result.score;
  pill.textContent = words.label;

  if (!text.trim()) {
    line.innerHTML = 'Type or paste a message above to check it.';
    lineHi.textContent = '';
    flags.innerHTML = '';
    heardBox.hidden = true;
    math.textContent = '';
    return;
  }

  line.innerHTML = words.en;
  lineHi.textContent = words.hi;

  flags.innerHTML = result.reasons
    .map((r) => `<li class="${r.weak ? 'weak' : ''}">
        <span class="flag-name">${escapeHtml(r.flag)}</span>
        <span class="flag-heard">“${escapeHtml(r.heard)}”</span>
        <span class="flag-tag">${r.weak ? 'everyday word' : '+' + r.weight}</span>
      </li>`)
    .join('');

  if (result.heard.length) {
    heardBox.hidden = false;
    heardText.innerHTML = highlight(text, result.heard);
  } else {
    heardBox.hidden = true;
  }

  const parts = [`Model on the wording alone: ${result.modelScore}.`];
  if (result.score > result.modelScore) parts.push(`The red-flag rules raised the score to ${result.score}.`);
  else if (result.score < result.modelScore) parts.push(`The context rules brought it down to ${result.score}.`);
  else if (result.reasons.length) parts.push('The rules agreed with it.');
  math.textContent = parts.join(' ');
}

function run() {
  if (!model) return;
  const text = msg.value;
  paint(analyze(text, model), text);
}

let timer = null;
msg.addEventListener('input', () => {
  clearTimeout(timer);
  timer = setTimeout(run, 120);
});

$('examples').addEventListener('click', (e) => {
  const btn = e.target.closest('button[data-sample]');
  if (!btn) return;
  msg.value = SAMPLES[btn.dataset.sample] ?? '';
  msg.dispatchEvent(new Event('input', { bubbles: true }));
  run();
});

fetch('./scam_model.json')
  .then((r) => {
    if (!r.ok) throw new Error('HTTP ' + r.status);
    return r.json();
  })
  .then((json) => {
    model = new ScamModel(json);
    run();
  })
  .catch(() => {
    line.innerHTML = 'The model file did not load, so this page cannot score a message right now. Reloading the page usually fixes it.';
    lineHi.textContent = '';
  });
