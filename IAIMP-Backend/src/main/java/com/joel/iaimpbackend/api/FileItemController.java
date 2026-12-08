package com.joel.iaimpbackend.api;

import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.entity.FileItem;
import com.joel.iaimpbackend.mapper.FileItemMapper;
import com.joel.iaimpbackend.support.FileStorageService;
import com.joel.iaimpbackend.support.FileUploadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/system/files")
@Tag(name = "文件")
public class FileItemController extends BaseCrudController<FileItem> {

    /** 仅这些图片允许内联展示；svg/html 等一律按附件下载，避免脚本执行。 */
    static final Set<String> INLINE_EXTENSIONS = Set.of("png", "jpg", "jpeg", "webp", "gif");

    private final FileItemMapper mapper;
    private final FileUploadService uploader;
    private final FileStorageService storage;

    public FileItemController(FileItemMapper mapper, FileUploadService uploader, FileStorageService storage) {
        super(mapper);
        this.mapper = mapper;
        this.uploader = uploader;
        this.storage = storage;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "上传文件（multipart，字段名 file）")
    public ApiResult<FileItem> upload(@RequestPart("file") MultipartFile file) {
        return ApiResult.ok(uploader.upload(file));
    }

    @GetMapping("/{id}/content")
    @Operation(summary = "下载/预览文件内容（鉴权）")
    public ResponseEntity<Resource> content(@PathVariable Long id) {
        FileItem entity = mapper.selectById(id);
        if (entity == null) {
            throw ApiException.notFound("记录不存在");
        }
        Path path = storage.resolve(entity.getUrl());
        if (!Files.isRegularFile(path)) {
            throw ApiException.notFound("文件不存在或已被删除");
        }
        String extension = extensionOf(path.getFileName().toString());
        MediaType mediaType = MediaTypeFactory.getMediaType(entity.getName())
                .orElse(MediaType.APPLICATION_OCTET_STREAM);
        String disposition = INLINE_EXTENSIONS.contains(extension) ? "inline" : "attachment";
        ContentDisposition contentDisposition = ContentDisposition.builder(disposition)
                .filename(sanitizeFilename(entity.getName()), StandardCharsets.UTF_8)
                .build();
        long length;
        try {
            length = Files.size(path);
        } catch (IOException e) {
            throw ApiException.notFound("文件不存在或已被删除");
        }
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition.toString())
                .contentLength(length)
                .body(new FileSystemResource(path));
    }

    @Override
    @DeleteMapping("/{id}")
    @Operation(summary = "删除文件（行 + 磁盘文件）")
    public ApiResult<Void> delete(@PathVariable Long id) {
        FileItem entity = mapper.selectById(id);
        if (entity == null) {
            throw ApiException.notFound("记录不存在");
        }
        if (mapper.deleteById(id) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        // 先删库再删文件：文件删除失败只 WARN，不回滚、不报 500
        storage.delete(entity.getUrl());
        return ApiResult.ok();
    }

    @PatchMapping("/{id}")
    @Operation(summary = "更新文件元数据")
    public ApiResult<FileItem> update(@PathVariable Long id, @RequestBody FileItem entity) {
        entity.setId(id);
        if (mapper.updateById(entity) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        return ApiResult.ok(mapper.selectById(id));
    }

    private static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** 过滤控制字符，避免响应头注入；中文名由 filename*=UTF-8'' 编码。 */
    static String sanitizeFilename(String name) {
        String cleaned = name == null ? "" : name.replaceAll("[\\r\\n\\p{Cntrl}]", "").trim();
        return cleaned.isEmpty() ? "download" : cleaned;
    }
}
