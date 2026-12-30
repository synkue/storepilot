package com.storepilot.modules.system.controller;

import com.storepilot.common.api.ApiResponse;
import com.storepilot.modules.system.service.FileService;
import com.storepilot.modules.system.service.FileService.FileVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "文件上传")
@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;

    @Operation(summary = "上传图片（jpg/png/gif/webp/bmp，≤5MB，校验文件头）")
    @PostMapping("/upload")
    public ApiResponse<FileVO> upload(@RequestParam("file") MultipartFile file,
                                      @RequestParam(required = false) String bizType) {
        return ApiResponse.ok(fileService.upload(file, bizType));
    }
}
