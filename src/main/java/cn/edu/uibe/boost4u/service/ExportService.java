package cn.edu.uibe.boost4u.service;

import com.lowagie.text.Document;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

@Service
public class ExportService {
    public String docx(String title, String markdown) {
        try (XWPFDocument document = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XWPFParagraph heading = document.createParagraph();
            heading.setStyle("Title");
            heading.createRun().setText(title == null || title.isBlank() ? "Boost4u 内容报告" : title);
            for (String line : lines(markdown)) {
                XWPFParagraph paragraph = document.createParagraph();
                paragraph.createRun().setText(line);
            }
            document.write(out);
            return Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception e) {
            return Base64.getEncoder().encodeToString((title + "\n\n" + markdown).getBytes(StandardCharsets.UTF_8));
        }
    }

    public String pdf(String title, String markdown) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document();
            PdfWriter.getInstance(document, out);
            document.open();
            document.add(new Paragraph(title == null || title.isBlank() ? "Boost4u 内容报告" : title));
            for (String line : lines(markdown)) document.add(new Paragraph(line));
            document.close();
            return Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception e) {
            return Base64.getEncoder().encodeToString((title + "\n\n" + markdown).getBytes(StandardCharsets.UTF_8));
        }
    }

    private String[] lines(String markdown) {
        if (markdown == null || markdown.isBlank()) return new String[]{"暂无正文"};
        return markdown.replace("\r", "").split("\n");
    }
}
