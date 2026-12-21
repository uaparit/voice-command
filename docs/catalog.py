#!/usr/bin/env python3
# Layout-treuer Mock-Katalog aller voice-command-Ansichten (aus view.c).
# 200x228, echte Pebble-Farben; Fonts durch DejaVu Bold angenaehert.
# Erzeugt docs/view_catalog.png neben dieser Datei.
import os
from PIL import Image, ImageDraw, ImageFont

W, H = 200, 228
TITLE_H = 40
HEAD_H = 30
MARGIN = 8
FD = '/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'

def f(px): return ImageFont.truetype(FD, px)

# Pebble GColors
PIC = (85, 170, 255)   # PictonBlue (neutral/system)
RED = (255, 0, 0)      # Fehler
GRN = (0, 255, 0)      # Erfolg
ORA = (255, 85, 0)     # Hinweis
YEL = (255, 255, 0)    # Yellow      -> SMS
BLU = (0, 85, 255)     # BlueMoon    -> Signal
CYA = (0, 255, 255)    # Cyan        -> Erinnerung
VIO = (170, 0, 255)    # VividViolet -> Notiz/Liste
CER = (0, 170, 255)    # VividCerulean-> Anrufen?
MAG = (255, 0, 255)    # Magenta     -> Aufnahme
GRY = (170, 170, 170)  # LightGray   -> neutral/verworfen
WHT = (255, 255, 255)
BLK = (0, 0, 0)
# Dunkle Balken -> weisse Schrift
DARK = {BLU, VIO, MAG, RED}

def wrap(draw, text, font, maxw):
    out = []
    for para in text.split('\n'):
        words = para.split(' ')
        line = ''
        for w in words:
            t = (line + ' ' + w).strip()
            if draw.textlength(t, font=font) <= maxw or not line:
                line = t
            else:
                out.append(line); line = w
        out.append(line)
    return out

def fit(draw, text, sizes, maxw, maxh):
    for px in sizes:
        fo = f(px)
        lines = wrap(draw, text, fo, maxw)
        lh = fo.getbbox('Ag')[3] + 4
        if len(lines) * lh <= maxh and all(draw.textlength(l, font=fo) <= maxw for l in lines):
            return fo, lines, lh
    fo = f(sizes[-1]); lines = wrap(draw, text, fo, maxw); lh = fo.getbbox('Ag')[3] + 4
    return fo, lines, lh

def ellipsize(draw, text, font, maxw):
    if draw.textlength(text, font=font) <= maxw:
        return text
    while text and draw.textlength(text + '…', font=font) > maxw:
        text = text[:-1]
    return text + '…'

def tile(s):
    im = Image.new('RGB', (W, H), BLK)
    d = ImageDraw.Draw(im)
    footer = s.get('footer')
    fh = 0
    if footer:
        ff = f(17); fl = wrap(d, footer, ff, W - 2 * MARGIN)
        flh = ff.getbbox('Ag')[3] + 2
        fh = len(fl) * flh + 8
    bottom = H - fh
    # Head bar (preview recipient/time) with font-fit so nothing clips
    top = TITLE_H + (HEAD_H if s.get('head') is not None else 0)
    if s.get('head') is not None:
        d.rectangle([0, TITLE_H, W, TITLE_H + HEAD_H], fill=BLK)
        hf = None
        for px in (22, 18, 16):
            hf = f(px)
            if d.textlength(s['head'], font=hf) <= W - 2 * MARGIN:
                break
        htxt = ellipsize(d, s['head'], hf, W - 2 * MARGIN)
        hw = d.textlength(htxt, font=hf)
        d.text(((W - hw) / 2, TITLE_H + 4), htxt, font=hf, fill=WHT)
        d.line([MARGIN, TITLE_H + HEAD_H - 1, W - MARGIN, TITLE_H + HEAD_H - 1], fill=WHT)
    body = s.get('body')
    if body:
        mode = s.get('mode', 'center')
        if mode == 'target':
            num = s.get('num')  # call confirm: phone number on its own line
            numh = HEAD_H if num else 0
            area_h = bottom - top - 2 * MARGIN - numh
            fo, lines, lh = fit(d, body, [40, 28, 24], W - 2 * MARGIN, area_h)
            y = top + MARGIN + (area_h - len(lines) * lh) / 2
            for l in lines:
                lw = d.textlength(l, font=fo); d.text(((W - lw) / 2, y), l, font=fo, fill=WHT); y += lh
            if num:
                nf = f(22); nw = d.textlength(num, font=nf)
                d.text(((W - nw) / 2, bottom - numh + 2), num, font=nf, fill=WHT)
        elif mode == 'preview':
            fo = f(23); lines = wrap(d, body, fo, W - 2 * MARGIN); lh = fo.getbbox('Ag')[3] + 4
            y = top + 2
            for l in lines:
                d.text((MARGIN, y), l, font=fo, fill=WHT); y += lh
        else:  # center
            fo, lines, lh = fit(d, body, [28, 24, 18], W - 2 * MARGIN, bottom - top - 2 * MARGIN)
            y = top + (bottom - top - len(lines) * lh) / 2
            for l in lines:
                lw = d.textlength(l, font=fo); d.text(((W - lw) / 2, y), l, font=fo, fill=WHT); y += lh
    # Footer: hint = white bar/black text; error reply = red bar/white text
    if footer:
        bg = s.get('footer_bg', WHT)
        d.rectangle([0, bottom, W, H], fill=bg)
        fg = WHT if bg in DARK else BLK
        y = bottom + 4
        for l in fl:
            lw = d.textlength(l, font=ff); d.text(((W - lw) / 2, y), l, font=ff, fill=fg); y += flh
    # Title bar: text color follows background darkness
    d.rectangle([0, 0, W, TITLE_H], fill=s['tbg'])
    tfg = WHT if s['tbg'] in DARK else BLK
    tf = f(27 if d.textlength(s['title'], font=f(27)) <= W - 2 * MARGIN else 21)
    tw = d.textlength(s['title'], font=tf)
    d.text(((W - tw) / 2, (TITLE_H - tf.getbbox('Ag')[3]) / 2), s['title'], font=tf, fill=tfg)
    return im

HINT_SEND = 'Select: senden\nBack: verwerfen'
HINT_SAVE = 'Select: speichern\nBack: verwerfen'

screens = [
    ('Idle', dict(title='Voice Command', tbg=PIC, body='Select, dann sprechen.')),
    ('Verbinde', dict(title='Verbinde ...', tbg=PIC, body="Gleich geht's los.")),
    ('Aufnahme', dict(title='Nehme auf', tbg=MAG, body='Jetzt sprechen!\nDanach Select.')),
    ('Erkenne', dict(title='Erkenne ...', tbg=PIC, body='')),
    ('Ziel SMS', dict(title='SMS', tbg=YEL, body='An Ingo', mode='target', footer='Select: Inhalt\nBack: nochmal')),
    ('Ziel Signal', dict(title='Signal', tbg=BLU, body='An Ingo', mode='target', footer='Select: Inhalt\nBack: nochmal')),
    ('Ziel Erinnerung', dict(title='Erinnerung', tbg=CYA, body='morgen 09:00', mode='target', footer='Select: Inhalt\nBack: nochmal')),
    ('Ziel Notiz', dict(title='Notiz', tbg=VIO, body='In Einkaufen', mode='target', footer='Select: Inhalt\nBack: nochmal')),
    ('Confirm SMS', dict(title='SMS', tbg=YEL, head='An: Ingo', body='Ich komme spaeter zum Essen.', mode='preview', footer=HINT_SEND)),
    ('Confirm Signal', dict(title='Signal', tbg=BLU, head='An: Ingo', body='Bis gleich!', mode='preview', footer=HINT_SEND)),
    ('Confirm (nochmal)', dict(title='SMS', tbg=YEL, head='An: Ingo', body='Ich komme spaeter zum Essen.', mode='preview', footer='Select: senden\nBack: nochmal')),
    ('Confirm Erinnerung', dict(title='Erinnerung', tbg=CYA, head='morgen 09:00', body='Zahnarzt anrufen', mode='preview', footer=HINT_SAVE)),
    ('Confirm Notiz', dict(title='Notiz', tbg=VIO, head='In: Einkaufen', body='Kartoffeln und Milch', mode='preview', footer=HINT_SAVE)),
    ('Confirm Liste', dict(title='Liste', tbg=VIO, head='Neue Liste', body='Urlaub', mode='preview', footer=HINT_SAVE)),
    ('Confirm Anruf', dict(title='Anrufen?', tbg=CER, body='Ingo', num='0170 1234567', mode='target', footer='Select: anrufen\nBack: verwerfen')),
    ('Erfolg', dict(title='Verstanden', tbg=GRN, body='SMS an Ingo gesendet')),
    ('Result Fehler', dict(title='Fehler', tbg=RED, body='Signal an Ingo', footer='Unregistered user', footer_bg=RED)),
    ('Fehler', dict(title='Fehler', tbg=RED, body='Keine Verbindung zum Handy.')),
    ('Hinweis', dict(title='Hinweis', tbg=ORA, body='Voice Command Service ist veraltet.')),
    ('Verworfen', dict(title='Verworfen', tbg=GRY, body='Select, dann sprechen.')),
    ('Anruf', dict(title='Klingelt', tbg=GRN, body='Ingo', footer='Select: auflegen\nBack: verlassen')),
    ('Handy suchen', dict(title='Suche Handy', tbg=GRN, body='', footer='Back: stoppen')),
    ('Erinnerung klingelt', dict(title='Erinnerung', tbg=CYA, body='Zahnarzt anrufen', mode='preview', footer='Back: stoppen')),
    ('Beenden?', dict(title='Beenden?', tbg=GRY, body='Voice Command schliessen?', footer='Select: beenden\nBack: zurueck')),
]

if __name__ == '__main__':
    cols = 4
    rows = (len(screens) + cols - 1) // cols
    pad, lab = 14, 20
    cw, ch = W + pad, H + lab + pad
    sheet = Image.new('RGB', (cols * cw + pad, rows * ch + pad), (30, 30, 34))
    sd = ImageDraw.Draw(sheet)
    lf = ImageFont.truetype(FD, 13)
    for i, (label, s) in enumerate(screens):
        r, c = divmod(i, cols)
        x = pad + c * cw
        y = pad + r * ch
        sd.text((x, y), label, font=lf, fill=(230, 230, 230))
        sheet.paste(tile(s), (x, y + lab))
        sd.rectangle([x, y + lab, x + W - 1, y + lab + H - 1], outline=(70, 70, 76))
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'view_catalog.png')
    sheet.save(out)
    print('saved', out, sheet.size, 'screens:', len(screens))
