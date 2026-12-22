import re, sys, subprocess, copy
import os
B = os.path.dirname(os.path.abspath(__file__)); W = os.path.join(B, '_out'); os.makedirs(W, exist_ok=True)
sys.path.insert(0, B)
from refs import REFS
from docx import Document
from docx.shared import Pt, Cm, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml.ns import qn
from docx.oxml import OxmlElement

repo = sys.argv[1]
src = open(os.path.join(B, 'src.md'), encoding='utf-8').read()

# --- citations, numbered by first appearance
order = []
def num(k):
    if k not in REFS: raise SystemExit('missing ref ' + k)
    if k not in order: order.append(k)
    return order.index(k) + 1
def rep(m):
    keys = [x.strip().lstrip('@') for x in m.group(1).split(';')]
    return '[' + ', '.join(str(num(k)) for k in keys) + ']'
body = re.sub(r'\[(@[^\]]+)\]', rep, src)
unused = [k for k in REFS if k not in order]
print('refs used', len(order), 'unused', unused)
reflist = '\n'.join(f'[{i+1}]\u00a0{REFS[k]}\n' for i, k in enumerate(order))
reflist = '\n'.join(f'::: {{custom-style="Referans"}}\n[{i+1}] {REFS[k]}\n:::\n' for i, k in enumerate(order))
body = body.replace('::REFS::', reflist)

def para(text, size=12, bold=False, after=0, before=0, pagebreak=False):
    r = f'<w:r><w:rPr><w:rFonts w:ascii="Times New Roman" w:hAnsi="Times New Roman" w:cs="Times New Roman"/>{"<w:b/>" if bold else ""}<w:sz w:val="{size*2}"/><w:szCs w:val="{size*2}"/></w:rPr><w:t xml:space="preserve">{text}</w:t></w:r>' if text else ''
    br = '<w:r><w:br w:type="page"/></w:r>' if pagebreak else ''
    return f'<w:p><w:pPr><w:jc w:val="center"/><w:spacing w:before="{before*20}" w:after="{after*20}"/></w:pPr>{r}{br}</w:p>'

cover = ''.join([
    para('KTÜ', 16, True, before=24, after=6),
    para('MÜHENDİSLİK FAKÜLTESİ', 14, True, after=6),
    para('BİLGİSAYAR MÜHENDİSLİĞİ BÖLÜMÜ', 14, True, after=150),
    para('TÜRKÇE İSTEM KULLANARAK GALERİDE', 16, True, after=0),
    para('FOTOĞRAF ARAMA', 16, True, after=150),
    para('MOBİL PROGRAMLAMA DERSİ DÖNEM PROJESİ', 14, True, after=0),
    para('ÖN RAPORU', 14, True, after=150),
    para('[ÖĞRENCİ NUMARASI] – Akif [SOYADI]', 12, True, after=6),
    para('[E-POSTA ADRESİ]', 12, False, after=0, pagebreak=True),
])
toc = ('<w:p><w:pPr><w:spacing w:after="240"/></w:pPr><w:r><w:rPr><w:rFonts w:ascii="Times New Roman" w:hAnsi="Times New Roman"/><w:b/><w:sz w:val="28"/></w:rPr><w:t>İçindekiler</w:t></w:r></w:p>'
       '<w:p><w:r><w:fldChar w:fldCharType="begin" w:dirty="true"/></w:r><w:r><w:instrText xml:space="preserve"> TOC \\o "1-3" \\h \\z \\u </w:instrText></w:r><w:r><w:fldChar w:fldCharType="separate"/></w:r><w:r><w:t>İçindekiler tablosunu güncelleyin.</w:t></w:r><w:r><w:fldChar w:fldCharType="end"/></w:r></w:p>'
       '<w:p><w:r><w:br w:type="page"/></w:r></w:p>')
md = '```{=openxml}\n' + cover + toc + '\n```\n\n' + body
open(os.path.join(W, 'rapor_pandoc.md'), 'w', encoding='utf-8').write(md)
open(os.path.join(W, 'rapor_body.md'), 'w', encoding='utf-8').write('<!-- Bu dosya docs/build/make.sh ile üretilir; düzenleme için docs/build/src.md -->\n\n' + body)

# --- reference docx
subprocess.run('pandoc -o ' + os.path.join(W, 'ref_default.docx') + ' --print-default-data-file reference.docx', shell=True, check=True)
d = Document(os.path.join(W, 'ref_default.docx'))
S = {st.name: st for st in d.styles}
def setfont(style, size=12, bold=None, color=True):
    f = style.font; f.name = 'Times New Roman'; f.size = Pt(size)
    rpr = style.element.get_or_add_rPr()
    rf = rpr.find(qn('w:rFonts'))
    if rf is None: rf = OxmlElement('w:rFonts'); rpr.insert(0, rf)
    for a in ('w:ascii','w:hAnsi','w:cs','w:eastAsia'): rf.set(qn(a), 'Times New Roman')
    for a in ('w:asciiTheme','w:hAnsiTheme','w:cstheme','w:eastAsiaTheme'):
        if rf.get(qn(a)) is not None: del rf.attrib[qn(a)]
    if bold is not None: f.bold = bold
    if color: f.color.rgb = RGBColor(0,0,0)
    f.italic = False if style.name.startswith('Heading') else f.italic
for st in d.styles:
    try:
        if st.type == 1 or st.type == 2:
            setfont(st, 12)
            if st.type == 1:
                pf = st.paragraph_format; pf.line_spacing = 1.0
                pf.space_after = Pt(6); pf.space_before = Pt(0)
    except Exception as e: pass
for name, size, before in (('Heading 1', 14, 12), ('Heading 2', 12, 10), ('Heading 3', 12, 8)):
    st = S[name]; setfont(st, size, True); st.paragraph_format.space_before = Pt(before); st.paragraph_format.space_after = Pt(6)
for name in ('Body Text', 'First Paragraph'):
    S[name].paragraph_format.alignment = WD_ALIGN_PARAGRAPH.JUSTIFY
for name in ('Compact',):
    S[name].paragraph_format.space_after = Pt(2)
cap = S['Table Caption']; cap.paragraph_format.alignment = WD_ALIGN_PARAGRAPH.CENTER; cap.font.italic = False
cap.paragraph_format.space_before = Pt(6)
ic = S['Image Caption']; ic.font.italic = False; ic.paragraph_format.alignment = WD_ALIGN_PARAGRAPH.CENTER
# Referans style
from docx.enum.style import WD_STYLE_TYPE
rs = d.styles.add_style('Referans', WD_STYLE_TYPE.PARAGRAPH); rs.base_style = S['Normal']
setfont(rs, 12); rs.paragraph_format.space_after = Pt(2); rs.paragraph_format.left_indent = Cm(0.8); rs.paragraph_format.first_line_indent = Cm(-0.8)
# table style: borders, 10pt
ts = S['Table']
tpr = ts.element.find(qn('w:tblPr'))
if tpr is None: tpr = OxmlElement('w:tblPr'); ts.element.append(tpr)
b = OxmlElement('w:tblBorders')
for side in ('top','left','bottom','right','insideH','insideV'):
    e = OxmlElement(f'w:{side}'); e.set(qn('w:val'),'single'); e.set(qn('w:sz'),'4'); e.set(qn('w:color'),'000000'); b.append(e)
tpr.append(b)
ts.font.size = Pt(12)
rpr = ts.element.get_or_add_rPr()
# section: A4, margins, footer page number
sec = d.sections[0]
sec.page_width = Cm(21); sec.page_height = Cm(29.7)
for m in ('left_margin','right_margin','top_margin','bottom_margin'): setattr(sec, m, Cm(2.5))
fp = sec.footer.paragraphs[0] if sec.footer.paragraphs else sec.footer.add_paragraph()
fp.alignment = WD_ALIGN_PARAGRAPH.CENTER
r = fp.add_run(); 
for t, txt in (('begin',None),(None,' PAGE '),('separate',None),(None,None),('end',None)):
    if t:
        fc = OxmlElement('w:fldChar'); fc.set(qn('w:fldCharType'), t); r._r.append(fc)
    elif txt:
        it = OxmlElement('w:instrText'); it.set(qn('xml:space'),'preserve'); it.text = txt; r._r.append(it)
    else:
        tt = OxmlElement('w:t'); tt.text = '1'; r._r.append(tt)
r.font.name = 'Times New Roman'; r.font.size = Pt(12)
d.save(os.path.join(W, 'ref.docx'))

subprocess.run(['pandoc', os.path.join(W, 'rapor_pandoc.md'), '-f', 'markdown+raw_attribute+pipe_tables+table_captions', '--reference-doc=' + os.path.join(W, 'ref.docx'),
                f'--resource-path={repo}/docs', '-o', os.path.join(W, 'rapor_raw.docx')], check=True)
print('built')
