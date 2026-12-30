package com.storepilot.modules.system.service;

import com.storepilot.common.exception.BizException;
import com.storepilot.common.security.AuthContext;
import com.storepilot.common.security.LoginUser;
import com.storepilot.modules.system.entity.SysFile;
import com.storepilot.modules.system.mapper.SysFileMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 本地磁盘存储实现（通过 FileVO.url 抽象，后续可替换为对象存储）。
 */
@Service
@RequiredArgsConstructor
public class FileService {

    private static final long MAX_SIZE = 5 * 1024 * 1024L;
    private static final Map<String, String> ALLOWED = Map.of(
            "jpg", "image/jpeg", "jpeg", "image/jpeg", "png", "image/png",
            "gif", "image/gif", "webp", "image/webp", "bmp", "image/bmp");

    private final SysFileMapper fileMapper;

    @Value("${storepilot.upload-dir:uploads}")
    private String uploadDir;

    public record FileVO(Long id, String url, String originalName, String mimeType, long sizeBytes, String bizType) {}

    public FileVO upload(MultipartFile file, String bizType) {
        Long tenantId = AuthContext.requireTenantId();
        LoginUser user = AuthContext.require();
        if (file == null || file.isEmpty()) throw BizException.badRequest("请选择要上传的文件");
        if (file.getSize() > MAX_SIZE) throw BizException.badRequest("文件大小不能超过 5MB");
        String rawName = file.getOriginalFilename() == null ? "image" : file.getOriginalFilename().replace("\\", "/");
        String original = rawName.substring(rawName.lastIndexOf('/') + 1).trim();
        if (original.isEmpty()) original = "image";
        if (original.length() > 180) original = original.substring(original.length() - 180);
        int dot = original.lastIndexOf('.');
        String ext = dot >= 0 ? original.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        String mime = ALLOWED.get(ext);
        if (mime == null) throw BizException.badRequest("仅支持 jpg、jpeg、png、gif、webp、bmp 图片上传");
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BizException(50000, 500, "读取上传文件失败");
        }
        if (!magicMatches(ext, bytes)) throw BizException.badRequest("文件内容与图片格式不匹配，请上传真实图片");

        String sub = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        String storedName = sub + "/" + UUID.randomUUID().toString().replace("-", "") + "." + ext;
        Path base = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path target = base.resolve(storedName).normalize();
        if (!target.startsWith(base)) throw BizException.badRequest("非法文件路径");
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
        } catch (IOException e) {
            throw new BizException(50000, 500, "文件保存失败，请稍后重试");
        }
        SysFile sf = new SysFile();
        sf.setTenantId(tenantId);
        sf.setOriginalName(original);
        sf.setStoredName(storedName);
        sf.setUrl("/uploads/" + storedName);
        sf.setMimeType(mime);
        sf.setSizeBytes((long) bytes.length);
        sf.setBizType(bizType == null || bizType.isBlank() ? null : bizType.trim());
        sf.setUploadedBy(user.getUserId());
        fileMapper.insert(sf);
        return new FileVO(sf.getId(), sf.getUrl(), sf.getOriginalName(), sf.getMimeType(), sf.getSizeBytes(), sf.getBizType());
    }

    private boolean magicMatches(String ext, byte[] b) {
        if (b.length < 4) return false;
        return switch (ext) {
            case "jpg", "jpeg" -> (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
            case "png" -> (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47;
            case "gif" -> b[0] == 'G' && b[1] == 'I' && b[2] == 'F';
            case "bmp" -> b[0] == 'B' && b[1] == 'M';
            case "webp" -> b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                    && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
            default -> false;
        };
    }
}
