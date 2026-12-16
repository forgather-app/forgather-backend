package com.forgather.fake;

import java.util.List;

import com.forgather.domain.model.Photo;
import com.forgather.domain.upload.domain.ContentsStorage;

/**
 * 테스트 중 필요한 경우 실제와 유사하게 구현한다.
 */
public class FakeContentStorage implements ContentsStorage {

    @Override
    public void deleteContents(List<String> contentPaths) {

    }

    @Override
    public String issueSignedUrl(String path) {
        return "test-prefix-" + path + "-test-suffix";
    }

    @Override
    public String issueSignedUrl(String path, String contentType, long contentLength) {
        return "test-prefix-" + path + "-test-suffix";
    }

    @Override
    public String issueReadUrl(String path) {
        return "https://example.test/" + path;
    }

    @Override
    public String getRootDirectory() {
        return "photogather/v2";
    }

    @Override
    public void deletePhotos(List<? extends Photo> deletedPhotos) {

    }
}
