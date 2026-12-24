package lab.dotbridge;

import java.nio.charset.StandardCharsets;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Problem;

/** Small, offline Markdown project. No scripting engine or external dependency. */
final class MiniSite {
    private MiniSite() {}
    private static String escape(String text) {
        return text.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
                .replace("\"","&quot;").replace("'","&#39;");
    }
    static String compile(String source) throws Problem {
        Workspace.safeText(source);
        String[] lines = source.split("\n",-1);
        if (!lines[0].startsWith("# ") || lines[0].trim().length() < 3 || lines[0].length()>130)
            throw new Problem(Code.INVALID_FILE);
        String title = escape(lines[0].substring(2).trim());
        StringBuilder page = new StringBuilder("<html><head><meta charset=\"utf-8\"/><title>")
            .append(title).append("</title></head><body><h1>").append(title).append("</h1>");
        for (int i=1; i<lines.length; i++) {
            if (!lines[i].trim().isEmpty()) page.append("\n<p>").append(escape(lines[i])).append("</p>");
        }
        String result = page.append("</body></html>\n").toString();
        if (result.getBytes(StandardCharsets.UTF_8).length > Workspace.MAX_BYTES) throw new Problem(Code.TOO_LARGE);
        return result;
    }

    // Parse ONLY compiler-generated output. Never pass an external file or URL to the XML parser.
    static boolean test(String page, String expectedTitle) {
        if (!page.startsWith("<html>") || page.contains("<!") || page.contains("<?")) return false;
        StringBuilder title = new StringBuilder(), heading = new StringBuilder();
        try {
            SAXParserFactory.newInstance().newSAXParser().parse(
                new java.io.ByteArrayInputStream(page.getBytes(StandardCharsets.UTF_8)), new DefaultHandler() {
                    String tag;
                    @Override public void startElement(String uri,String local,String q,Attributes attrs) { tag = q; }
                    @Override public void endElement(String uri,String local,String q) { tag = ""; }
                    @Override public void characters(char[] data, int start, int count) {
                        if ("title".equals(tag)) title.append(data, start, count);
                        if ("h1".equals(tag)) heading.append(data, start, count);
                    }
                });
            return expectedTitle.contentEquals(title) && expectedTitle.contentEquals(heading);
        } catch (Exception e) { return false; }
    }
}
