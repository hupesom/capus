package com.example.trade.service;

import com.aliyun.oss.OSS;
import com.aliyun.oss.model.ObjectMetadata;
import com.example.trade.except.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 阿里云 OSS 图片上传。
 *
 * @Lazy 注入 OSS 客户端：没配 AccessKey 时其他接口照样可用，只有上传时才报错。
 */
@Service
@Slf4j
public class OssService {

    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
    /** 后缀白名单：不限制的话可以往公网 bucket 传 .html/.svg，形成存储型 XSS */
    private static final Set<String> ALLOWED_EXT =
            Set.of(".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp");

    @Autowired
    @Lazy
    private OSS ossClient;

    @Value("${aliyun.oss.bucketName}")
    private String bucketName;

    @Value("${aliyun.oss.endpoint}")
    private String endpoint;

    @Value("${aliyun.oss.accessKeyId:}")
    private String accessKeyId;

    public String uploadFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("上传文件不能为空");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BusinessException("图片大小不能超过 5MB");
        }
        if (accessKeyId == null || accessKeyId.isBlank()) {
            throw new BusinessException("文件上传未配置 OSS 密钥，请设置环境变量 ALIYUN_OSS_ID 和 ALIYUN_OSS_SECRET");
        }

        String originalFilename = file.getOriginalFilename();
        String ext = "";
        if (originalFilename != null && originalFilename.lastIndexOf(".") > -1) {
            ext = originalFilename.substring(originalFilename.lastIndexOf("."));
        }
        String lowerExt = ext.toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXT.contains(lowerExt)) {
            throw new BusinessException("只允许上传 jpg / jpeg / png / gif / webp / bmp 图片");
        }

        // UUID 重命名：避免同名覆盖，中文名在 URL 里也不会乱码
        String objectName = UUID.randomUUID() + lowerExt;
        try (InputStream inputStream = file.getInputStream()) {
            ObjectMetadata objectMetadata = new ObjectMetadata();
            objectMetadata.setContentLength(file.getSize());
            objectMetadata.setContentType(getContentType(lowerExt));
            ossClient.putObject(bucketName, objectName, inputStream, objectMetadata);
            return buildUrl(objectName);
        } catch (Exception e) {
            // SDK 异常里可能带 endpoint / bucket / 密钥信息，不回显给前端
            log.error("OSS 上传失败", e);
            throw new BusinessException("文件上传失败，请稍后重试");
        }
    }

    private String getContentType(String ext) {
        switch (ext) {
            case ".jpg":
            case ".jpeg":
                return "image/jpeg";
            case ".png":
                return "image/png";
            case ".gif":
                return "image/gif";
            case ".webp":
                return "image/webp";
            case ".bmp":
                return "image/bmp";
            default:
                return "application/octet-stream";
        }
    }

    /** https://{bucket}.{host}/{objectName} */
    private String buildUrl(String objectName) {
        String host = endpoint;
        if (host.startsWith("https://")) {
            host = host.substring("https://".length());
        } else if (host.startsWith("http://")) {
            host = host.substring("http://".length());
        }
        return "https://" + bucketName + "." + host + "/" + objectName;
    }
}
