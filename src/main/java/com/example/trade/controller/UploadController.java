package com.example.trade.controller;

import com.example.trade.entity.Result;
import com.example.trade.service.OssService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 图片上传：具体校验（大小、后缀白名单）在 OssService 里做 */
@RestController
@RequestMapping("upload")
public class UploadController {

    @Autowired
    private OssService ossService;

    @PostMapping
    public Result<String> upload(@RequestParam("file") MultipartFile file) {
        return Result.success(ossService.uploadFile(file));
    }
}
