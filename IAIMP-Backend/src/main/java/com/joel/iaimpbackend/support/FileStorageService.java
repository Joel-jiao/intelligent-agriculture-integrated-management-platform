package com.joel.iaimpbackend.support;

import com.joel.iaimpbackend.common.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 本地磁盘文件存储（可替换实现）。
 *
 * <p>约定：
 * <ul>
 *   <li>二进制落在 {@code root/yyyy/MM/F-xx.ext}，数据库 {@code files.url} 只存该相对路径；</li>
 *   <li>扩展名只取原始文件名的一部分并白名单化（小写字母/数字，≤10 位），否则回退 {@code .bin}；</li>
 *   <li>{@link #resolve} 归一化后必须仍在根目录内，杜绝路径穿越；</li>
 *   <li>不发公网 URL、不做静态目录映射：下载必须经鉴权接口。</li>
 * </ul>
 *
 * <p>单实例假设：本地盘不共享，多实例部署需改为共享卷或对象存储。
 */
@Service
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);

    private static final Pattern SAFE_EXTENSION = Pattern.compile("[a-z0-9]{1,10}");
    private static final DateTimeFormatter MONTH_DIR = DateTimeFormatter.ofPattern("yyyy/MM");

    private final Path root;

    @Autowired
    public FileStorageService(@Value("${app.storage.root:./uploads}") String root) {
        this(Paths.get(root));
    }

    /** 供单测直接指定临时目录。 */
    FileStorageService(Path root) {
        this.root = root.toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.root);
        } catch (IOException e) {
            throw new IllegalStateException("无法创建文件存储根目录：" + this.root, e);
        }
    }

    /**
     * 流式落盘并返回相对路径（{@code yyyy/MM/no.ext}）。
     * 不覆盖同名文件：发号单调，重复落盘会直接失败而不是静默覆盖。
     */
    public String store(String no, String originalName, InputStream content) {
        String relative = LocalDate.now().format(MONTH_DIR) + "/" + sanitizeSegment(no) + extensionOf(originalName);
        Path target = resolve(relative);
        try {
            Files.createDirectories(target.getParent());
            Files.copy(content, target);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "文件写入失败");
        }
        return relative;
    }

    /** 相对路径 → 绝对路径；越界（穿越/绝对路径）一律 400。 */
    public Path resolve(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw ApiException.badRequest("文件路径不能为空");
        }
        Path target = root.resolve(relativePath).normalize();
        if (!target.startsWith(root)) {
            throw ApiException.badRequest("非法的存储路径");
        }
        return target;
    }

    /** 尽力删除；失败只记 WARN，不向上抛（删除顺序：先删库再删文件）。 */
    public void delete(String relativePath) {
        try {
            Path target = resolve(relativePath);
            Files.deleteIfExists(target);
        } catch (IOException | RuntimeException e) {
            log.warn("删除文件失败（已忽略）：path={}，原因={}", relativePath, e.getMessage());
        }
    }

    /** 白名单扩展名（含点）；不安全或缺失时回退 {@code .bin}。 */
    static String extensionOf(String originalName) {
        String base = basename(originalName);
        int dot = base.lastIndexOf('.');
        if (dot < 0 || dot == base.length() - 1) {
            return ".bin";
        }
        String ext = base.substring(dot + 1).toLowerCase(Locale.ROOT);
        return SAFE_EXTENSION.matcher(ext).matches() ? "." + ext : ".bin";
    }

    /** 只保留文件名部分（兼容 / 与 \），避免路径段进入存储名或展示名。 */
    public static String basename(String name) {
        if (name == null) {
            return "";
        }
        String normalized = name.trim().replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        return slash >= 0 ? normalized.substring(slash + 1) : normalized;
    }

    /** 存储名中的业务编号只允许安全字符；异常值不参与路径拼接。 */
    private static String sanitizeSegment(String value) {
        String cleaned = value == null ? "" : value.replaceAll("[^A-Za-z0-9_-]", "");
        return cleaned.isEmpty() ? "file" : cleaned;
    }
}
