package com.forgather.domain.host.dto;

import com.forgather.domain.host.model.Host;
import com.forgather.global.validation.TextSize;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;

@Schema(description = "프로필 수정 요청. null인 필드는 변경하지 않고, 빈 문자열은 값을 제거한다. (닉네임은 빈 문자열 불가)")
public record UpdateHostProfileRequest(

    @Schema(description = "닉네임 (최대 " + Host.MAX_NICKNAME_LENGTH + "자)",
        example = "포스티", maxLength = Host.MAX_NICKNAME_LENGTH, nullable = true)
    @TextSize(max = Host.MAX_NICKNAME_LENGTH)
    String nickname,

    @Schema(description = "한 줄 소개 (최대 50자, 빈 문자열이면 제거)", example = "안녕하세요, 포게더 작가입니다.", nullable = true)
    String introduction,

    @Schema(description = "링크 URL (http(s), 최대 2048자, 빈 문자열이면 제거)", example = "https://forgather.app/", nullable = true)
    String linkUrl,

    @Valid
    @Schema(description = "새로 업로드한 프로필 사진. 전달하면 기존 사진을 교체한다.", nullable = true)
    RegisterHostProfilePhotoRequest photo,

    @Schema(description = "프로필 사진 삭제 여부. photo 없이 true면 사진을 제거한다.", example = "true", nullable = true)
    Boolean isDeletePhoto
) {

    public boolean isDeletingPhoto() {
        return isDeletePhoto != null && isDeletePhoto;
    }
}
