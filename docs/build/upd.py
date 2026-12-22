import uno, sys, time, subprocess, os
from com.sun.star.beans import PropertyValue
def pv(n,v):
    p=PropertyValue(); p.Name=n; p.Value=v; return p
inp, outdocx, outpdf = sys.argv[1:4]
proc = subprocess.Popen(['soffice','--headless','--invisible','--nologo','--norestore','--accept=socket,host=localhost,port=2002;urp;'])
ctx=None
for i in range(60):
    try:
        local=uno.getComponentContext()
        res=local.ServiceManager.createInstanceWithContext('com.sun.star.bridge.UnoUrlResolver',local)
        ctx=res.resolve('uno:socket,host=localhost,port=2002;urp;StarOffice.ComponentContext'); break
    except Exception: time.sleep(1)
desk=ctx.ServiceManager.createInstanceWithContext('com.sun.star.frame.Desktop',ctx)
doc=desk.loadComponentFromURL(uno.systemPathToFileUrl(inp),'_blank',0,(pv('Hidden',True),))
idx=doc.getDocumentIndexes()
for i in range(idx.getCount()): idx.getByIndex(i).update()
doc.refresh()
for i in range(idx.getCount()): idx.getByIndex(i).update()
doc.storeToURL(uno.systemPathToFileUrl(outdocx),(pv('FilterName','MS Word 2007 XML'),))
doc.storeToURL(uno.systemPathToFileUrl(outpdf),(pv('FilterName','writer_pdf_Export'),))
print('pages', doc.getCurrentController().getPropertyValue('PageCount') if False else '')
doc.close(True)
try: desk.terminate()
except Exception: pass
proc.wait(timeout=30)
