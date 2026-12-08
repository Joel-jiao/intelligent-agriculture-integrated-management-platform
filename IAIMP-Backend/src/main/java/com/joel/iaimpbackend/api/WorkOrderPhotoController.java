package com.joel.iaimpbackend.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.joel.iaimpbackend.common.exception.ApiException;
import com.joel.iaimpbackend.common.result.ApiResult;
import com.joel.iaimpbackend.common.result.PageResult;
import com.joel.iaimpbackend.common.security.DataScopeService;
import com.joel.iaimpbackend.entity.FileItem;
import com.joel.iaimpbackend.entity.WorkOrder;
import com.joel.iaimpbackend.entity.WorkOrderPhoto;
import com.joel.iaimpbackend.mapper.FileItemMapper;
import com.joel.iaimpbackend.mapper.WorkOrderMapper;
import com.joel.iaimpbackend.mapper.WorkOrderPhotoMapper;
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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 工单现场照片：二进制落 {@code files} + 本地磁盘（C4），关联行挂工单。
 *
 * <p>权限形状与 work-order-executions 一致：农户（APP_TASKS）可传可看，
 * 删除仅农场管理员（FARM）；所有读写都按照片 → 工单 → plotId 做数据范围校验。
 */
@RestController
@RequestMapping("/api/v1/farm/work-order-photos")
@Tag(name = "工单现场照片")
public class WorkOrderPhotoController {

    private final WorkOrderPhotoMapper mapper;
    private final FileItemMapper fileMapper;
    private final WorkOrderMapper workOrderMapper;
    private final DataScopeService dataScope;
    private final FileUploadService uploader;
    private final FileStorageService storage;

    public WorkOrderPhotoController(WorkOrderPhotoMapper mapper, FileItemMapper fileMapper,
                                    WorkOrderMapper workOrderMapper, DataScopeService dataScope,
                                    FileUploadService uploader, FileStorageService storage) {
        this.mapper = mapper;
        this.fileMapper = fileMapper;
        this.workOrderMapper = workOrderMapper;
        this.dataScope = dataScope;
        this.uploader = uploader;
        this.storage = storage;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "上传现场照片（multipart：file + workOrderId）")
    public ApiResult<WorkOrderPhoto> create(@RequestPart("file") MultipartFile file,
                                            @RequestParam("workOrderId") Long workOrderId) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("上传文件不能为空");
        }
        String contentType = file.getContentType();
        if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
            throw ApiException.badRequest("现场照片仅支持图片文件");
        }
        WorkOrder order = requireOrder(workOrderId);
        dataScope.assertPlotAllowed(order.getPlotId());

        // 1) 落 files 行（发号、落盘、插库）
        FileItem fileItem = uploader.upload(file);
        // 2) 插照片关联行；失败时回滚已写的 files 行并删磁盘文件
        WorkOrderPhoto photo = new WorkOrderPhoto();
        photo.setWorkOrderId(workOrderId);
        photo.setFileId(fileItem.getId());
        photo.setUploader(fileItem.getUploader());
        try {
            mapper.insert(photo);
        } catch (RuntimeException e) {
            storage.delete(fileItem.getUrl());
            throw e;
        }
        return ApiResult.ok(photo);
    }

    @GetMapping
    @Operation(summary = "照片列表（可按 workOrderId 过滤）")
    public ApiResult<PageResult<WorkOrderPhoto>> page(@RequestParam(defaultValue = "1") long page,
                                                      @RequestParam(defaultValue = "10") long size,
                                                      @RequestParam(required = false) Long workOrderId) {
        Set<Long> scope = dataScope.plotIds();
        if (scope != null && scope.isEmpty()) {
            return emptyPage(page, size);
        }
        List<Long> orderIds;
        if (workOrderId != null) {
            WorkOrder order = requireOrder(workOrderId);
            if (!isVisibleOrder(order)) {
                return emptyPage(page, size);
            }
            orderIds = List.of(workOrderId);
        } else if (scope != null) {
            orderIds = workOrderMapper.selectList(
                            new LambdaQueryWrapper<WorkOrder>().in(WorkOrder::getPlotId, scope))
                    .stream().map(WorkOrder::getId).toList();
            if (orderIds.isEmpty()) {
                return emptyPage(page, size);
            }
        } else {
            orderIds = null;
        }
        LambdaQueryWrapper<WorkOrderPhoto> wrapper = new LambdaQueryWrapper<>();
        if (orderIds != null) {
            wrapper.in(WorkOrderPhoto::getWorkOrderId, orderIds);
        }
        wrapper.orderByAsc(WorkOrderPhoto::getId);
        IPage<WorkOrderPhoto> p = mapper.selectPage(new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100)), wrapper);
        return ApiResult.ok(PageResult.of(p));
    }

    @GetMapping("/{id}/content")
    @Operation(summary = "照片内容（图片 inline 展示）")
    public ResponseEntity<Resource> content(@PathVariable Long id) {
        WorkOrderPhoto photo = mapper.selectById(id);
        if (photo == null) {
            throw ApiException.notFound("记录不存在");
        }
        FileItem fileItem = fileMapper.selectById(photo.getFileId());
        if (fileItem == null) {
            throw ApiException.notFound("文件不存在或已被删除");
        }
        if (!isVisibleOrder(requireOrder(photo.getWorkOrderId()))) {
            throw ApiException.forbidden("无权访问该数据");
        }
        Path path = storage.resolve(fileItem.getUrl());
        if (!Files.isRegularFile(path)) {
            throw ApiException.notFound("文件不存在或已被删除");
        }
        MediaType mediaType = MediaTypeFactory.getMediaType(fileItem.getName())
                .orElse(MediaType.APPLICATION_OCTET_STREAM);
        ContentDisposition contentDisposition = ContentDisposition.builder("inline")
                .filename(FileItemController.sanitizeFilename(fileItem.getName()), StandardCharsets.UTF_8)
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

    @DeleteMapping("/{id}")
    @Operation(summary = "删除照片（照片行 + files 行 + 磁盘文件）")
    @Transactional
    public ApiResult<Void> delete(@PathVariable Long id) {
        WorkOrderPhoto photo = mapper.selectById(id);
        if (photo == null) {
            throw ApiException.notFound("记录不存在");
        }
        FileItem fileItem = fileMapper.selectById(photo.getFileId());
        if (mapper.deleteById(id) == 0) {
            throw ApiException.notFound("记录不存在");
        }
        if (fileItem != null) {
            fileMapper.deleteById(fileItem.getId());
        }
        // 两行都在事务内删除；文件删除失败只 WARN，不回滚
        if (fileItem != null) {
            storage.delete(fileItem.getUrl());
        }
        return ApiResult.ok();
    }

    private WorkOrder requireOrder(Long workOrderId) {
        if (workOrderId == null) {
            throw ApiException.badRequest("缺少工单编号");
        }
        WorkOrder order = workOrderMapper.selectById(workOrderId);
        if (order == null) {
            throw ApiException.notFound("工单不存在");
        }
        return order;
    }

    /** 农户按 plotScope 过滤；管理员等（scope == null）全量可见。 */
    private boolean isVisibleOrder(WorkOrder order) {
        Set<Long> scope = dataScope.plotIds();
        return scope == null || scope.contains(order.getPlotId());
    }

    private ApiResult<PageResult<WorkOrderPhoto>> emptyPage(long page, long size) {
        Page<WorkOrderPhoto> p = new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
        p.setRecords(List.of());
        p.setTotal(0);
        return ApiResult.ok(PageResult.of(p));
    }
}
