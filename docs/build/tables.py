import sys
from docx import Document
from docx.shared import Cm
from docx.oxml.ns import qn
from docx.oxml import OxmlElement
d = Document(sys.argv[1])
TOTAL = 16.0
for t in d.tables:
    ncol = len(t.columns)
    mx = [0]*ncol
    for row in t.rows:
        for i, c in enumerate(row.cells):
            words = c.text.split()
            mx[i] = max(mx[i], min(len(c.text), 45), max([len(w) for w in words] or [1]) + 2)
    w = [max(9, m+5) for m in mx]
    hdr=[c.text.strip() for c in t.rows[0].cells]
    w = [21 if h=='Tarih' else x for h,x in zip(hdr,w)]
    s = sum(w); widths = [TOTAL * x / s for x in w]
    tblPr = t._tbl.tblPr
    tw = tblPr.find(qn('w:tblW'))
    if tw is None: tw = OxmlElement('w:tblW'); tblPr.append(tw)
    tw.set(qn('w:type'), 'dxa'); tw.set(qn('w:w'), str(int(TOTAL*567)))
    lay = OxmlElement('w:tblLayout'); lay.set(qn('w:type'), 'fixed'); tblPr.append(lay)
    grid = t._tbl.tblGrid
    for i, gc in enumerate(grid.findall(qn('w:gridCol'))):
        gc.set(qn('w:w'), str(int(widths[i]*567)))
    for row in t.rows:
        for i, c in enumerate(row.cells):
            c.width = Cm(widths[i])
d.save(sys.argv[2])
print('tables', len(d.tables))
