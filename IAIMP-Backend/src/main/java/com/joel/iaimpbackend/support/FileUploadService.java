package com.joel.iaimpbackend.support;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.security.CurrentUser;
import com.joel.iaimpbackend.entity.FileItem;
import com.joel.iaimpbackend.mapper.FileItemMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Locale;

/**
 * 文件上传共用逻辑（C4 `/system/files/upload` 与 C5 工单照片共用）。
 *
 * <p>流程：发号 {@code F-xx} → 流式落盘 → 组装 {@link FileItem} → 插库；
 * 数据库写入失败时清理已落盘文件，避免孤儿文件。整体在一个事务内
 * （文件系统操作不受事务保护，靠「失败即删」补偿）。
 */
@Service
public class FileUploadService {

    private static final BigDecimal MIN_SIZE_MB = new BigDecimal("0.001");
    private static final BigDecimal BYTES_PER_MB = BigDecimal.valueOf(1024L * 1024L);

    private final FileItemMapper fileMapper;
    private final NaturalKeyGenerator generator;
    private final FileStorageService storage;

    public FileUploadService(FileItemMapper fileMapper, NaturalKeyGenerator generator, FileStorageService storage) {
        this.fileMapper = fileMapper;
        this.generator = generator;
        this.storage = storage;
    }

    /** 校验非空并落盘 + 落库；返回含 id / url 的文件行。 */
    @Transactional
    public FileItem upload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("上传文件不能为空");
        }
        String name = FileStorageService.basename(file.getOriginalFilename());
        if (name.isBlank()) {
            name = "未命名文件";
        }
        String no = generator.next("files.no", "files", "no", "F-", 2, false);
        String relative;
        try (InputStream in = file.getInputStream()) {
            relative = storage.store(no, name, in);
        } catch (IOException e) {
            throw ApiException.badRequest("读取上传文件失败");
        }

        FileItem entity = new FileItem();
        entity.setNo(no);
        entity.setName(name);
        entity.setType(resolveType(file.getContentType()));
        entity.setSizeMB(toSizeMB(file.getSize()));
        entity.setUploader(currentUploader());
        entity.setUploadedAt(LocalDateTime.now());
        entity.setUrl(relative);
        try {
            fileMapper.insert(entity);
        } catch (RuntimeException e) {
            // 数据库写入失败时清理已落盘文件，避免孤儿文件
            storage.delete(relative);
            throw e;
        }
        return entity;
    }

    private static String resolveType(String contentType) {
        if (contentType == null) {
            return "文档";
        }
        String lower = contentType.toLowerCase(Locale.ROOT);
        if (lower.startsWith("image/")) {
            return "图片";
        }
        if (lower.startsWith("video/")) {
            return "视频";
        }
        return "文档";
    }

    private static BigDecimal toSizeMB(long bytes) {
        BigDecimal sizeMB = BigDecimal.valueOf(bytes).divide(BYTES_PER_MB, 3, RoundingMode.HALF_UP);
        return sizeMB.compareTo(MIN_SIZE_MB) < 0 ? MIN_SIZE_MB : sizeMB;
    }

    /** 上传人取当前登录用户，不接受请求体伪造。 */
    private static String currentUploader() {
        CurrentUser.User user = CurrentUser.get();
        if (user != null && user.name() != null && !user.name().isBlank()) {
            return user.name();
        }
        return "系统";
    }
}
