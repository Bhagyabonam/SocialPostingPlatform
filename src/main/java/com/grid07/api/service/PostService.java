package com.grid07.api.service;

import com.grid07.api.dto.request.AddCommentRequest;
import com.grid07.api.dto.request.CreatePostRequest;
import com.grid07.api.dto.request.LikePostRequest;
import com.grid07.api.dto.response.CommentResponse;
import com.grid07.api.dto.response.LikeResponse;
import com.grid07.api.dto.response.PostResponse;

public interface PostService {

    PostResponse createPost(CreatePostRequest request);

    CommentResponse addComment(Long postId, AddCommentRequest request);

    LikeResponse likePost(Long postId, LikePostRequest request);

    PostResponse getPost(Long postId);
}
