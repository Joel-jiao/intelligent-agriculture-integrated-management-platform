package com.joel.iaimpbackend.support;

import com.lowagie.text.pdf.BaseFont;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;

/**
 * PDF 中文字体（随包 TrueType，见 resources/fonts/README.txt 授权说明）。
 *
 * <p>IDENTITY_H 横向 identity 编码 + EMBEDDED 嵌入，漏掉任一参数中文会渲染为空白。
 * 字体加载一次并缓存（BaseFont 非线程安全不可变共享由 iText 内部保证，多文档并发使用是官方推荐用法）。
 */
@Service
public class PdfFontService {

    private static final String FONT_PATH = "fonts/NotoSansSC-Regular.ttf";

    private volatile BaseFont cached;

    public BaseFont baseFont() {
        BaseFont font = cached;
        if (font == null) {
            synchronized (this) {
                if (cached == null) {
                    try {
                        cached = BaseFont.createFont(FONT_PATH, BaseFont.IDENTITY_H, BaseFont.EMBEDDED,
                                true, readClasspath(FONT_PATH), null, false);
                    } catch (IOException e) {
                        throw new IllegalStateException("无法读取内置 PDF 字体：" + FONT_PATH, e);
                    } catch (com.lowagie.text.DocumentException e) {
                        throw new IllegalStateException("内置字体不是有效的 TrueType 文件：" + FONT_PATH, e);
                    }
                }
                font = cached;
            }
        }
        return font;
    }

    private static byte[] readClasspath(String path) throws IOException {
        try (var in = new ClassPathResource(path).getInputStream()) {
            return in.readAllBytes();
        }
    }
}
