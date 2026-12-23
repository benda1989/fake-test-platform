package org.jeecg.modules.community;

import java.util.*;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;
import org.jsoup.select.NodeVisitor;

import static org.jeecg.modules.community.Community.check;
import static org.jeecg.modules.community.Community.text;

/** One instance per business record. HTML is optional; legacy callers send only plain text. */
final class RichContent {
    record Body(String plain, String html) {}

    private static final Cleaner CLEANER = new Cleaner(new Safelist()
        .addTags("p","br","hr","strong","b","em","i","u","s","strike","del","mark","sub","sup",
            "h1","h2","h3","h4","h5","h6","blockquote","pre","code","ul","ol","li",
            "table","thead","tbody","tfoot","tr","th","td","a","img")
        .addAttributes("a","href").addProtocols("a","href","http","https")
        .addEnforcedAttribute("a","rel","noopener noreferrer nofollow")
        .addAttributes("img","src","alt"));
    private static final String UUID_PATTERN = "[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}";
    private static final Pattern FILE = Pattern.compile(UUID_PATTERN);
    private static final Pattern IMAGE = Pattern.compile("/community-file/("+UUID_PATTERN+")");
    private static final Pattern LINK = Pattern.compile("(?i)https?://[^\\s/]\\S*");
    private static final Pattern VISIBLE = Pattern.compile("[^\\p{Z}\\p{C}]");

    private final Set<String> images = new LinkedHashSet<>();
    private final List<String> attachments;

    RichContent(List<String> attachmentIds) {
        attachments = attachmentIds == null ? List.of() : attachmentIds;
        check(attachments.size() <= 10 && attachments.stream().allMatch(id -> id != null && FILE.matcher(id).matches()),
            "附件编号或数量不正确");
    }

    String attachmentCsv() {
        return attachments.isEmpty() ? null : String.join(",", attachments);
    }

    void bind(CommunityFiles files, String kind, long id) {
        files.bind(kind, id, images, attachments);
    }

    Body read(String plain, String rawHtml, int limit) {
        if (rawHtml == null) return new Body(text(plain, limit), null);
        check(rawHtml.length() <= 64 * 1024, "格式内容过多，请减少排版或分段提交");
        var source = Jsoup.parseBodyFragment(rawHtml);
        source.select("script,style,template,svg,math,iframe,object").remove();
        var doc = CLEANER.clean(source);
        doc.outputSettings().prettyPrint(false);
        var body = doc.body();
        for (var link : body.select("a")) {
            if (!LINK.matcher(link.attr("href")).matches()) link.unwrap();
        }
        for (var img : body.select("img")) {
            var match = IMAGE.matcher(img.attr("src"));
            if (match.matches()) images.add(match.group(1));
            else img.remove();
        }
        // Ignore any separate client-supplied plain text for rich input.
        String value = extract(body);
        check(VISIBLE.matcher(value).find(), "请填写正文文字");
        return new Body(text(value, limit), body.html());
    }

    private static String extract(Element body) {
        StringBuilder result = new StringBuilder();
        body.traverse(new NodeVisitor() {
            private void boundary() {
                if (!result.isEmpty() && result.charAt(result.length()-1) != '\n') result.append('\n');
            }
            @Override public void head(Node node, int depth) {
                check(depth <= 64, "内容嵌套层级过多");
                if (node instanceof TextNode t) result.append(t.getWholeText());
                else if (node.nameIs("br")) result.append('\n');
                else if (node instanceof Element e && e.isBlock()) boundary();
            }
            @Override public void tail(Node node, int depth) {
                if (node instanceof Element e && e.isBlock()) boundary();
            }
        });
        return result.toString().replace('\u00a0',' ').strip();
    }
}
