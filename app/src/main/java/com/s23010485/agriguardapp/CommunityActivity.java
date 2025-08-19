package com.s23010485.agriguardapp; // Adjust package name

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class CommunityActivity extends AppCompatActivity {

    private static final String TAG = "CommunityActivity";
    private final OkHttpClient httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS) // Increase timeout for image uploads
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build(); // OkHttpClient instance

    private FirebaseAuth mAuth;
    private FirebaseUser currentUser;

    private RecyclerView recyclerViewPosts;
    private PostsAdapter postsAdapter;
    private List<Post> postList;
    private ProgressBar progressBarLoadingPosts;
    private FloatingActionButton fabCreatePost;

    // For creating a new post
    private AlertDialog createPostDialog;
    private Uri selectedImageUri;
    private ImageView imageViewSelected;

    // ActivityResultLauncher for image picking
    private ActivityResultLauncher<String> pickImageLauncher;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_community); // Ensure this layout exists

        mAuth = FirebaseAuth.getInstance();
        currentUser = mAuth.getCurrentUser();

        // Initialize UI components
        recyclerViewPosts = findViewById(R.id.recyclerViewPosts);
        progressBarLoadingPosts = findViewById(R.id.progressBarLoadingPosts);
        fabCreatePost = findViewById(R.id.fabCreatePost);

        postList = new ArrayList<>();
        postsAdapter = new PostsAdapter(postList);
        recyclerViewPosts.setLayoutManager(new LinearLayoutManager(this));
        recyclerViewPosts.setAdapter(postsAdapter);

        // Initialize image picker launcher
        pickImageLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null) {
                        selectedImageUri = uri;
                        if (imageViewSelected != null) {
                            imageViewSelected.setImageURI(selectedImageUri);
                            imageViewSelected.setVisibility(View.VISIBLE);
                        }
                    } else {
                        selectedImageUri = null; // Clear if nothing selected
                        if (imageViewSelected != null) {
                            imageViewSelected.setImageDrawable(null);
                            imageViewSelected.setVisibility(View.GONE);
                        }
                    }
                }
        );

        fabCreatePost.setOnClickListener(v -> showCreatePostDialog());

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        fetchPosts(); // Fetch posts when activity starts
    }

    // --- Create Post Dialog and Logic ---
    private void showCreatePostDialog() {
        if (currentUser == null) {
            Toast.makeText(this, "You need to be logged in to create a post.", Toast.LENGTH_SHORT).show();
            // Redirect to login or handle appropriately
            return;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LayoutInflater inflater = getLayoutInflater();
        View dialogView = inflater.inflate(R.layout.dialog_create_post, null); // Create this layout
        builder.setView(dialogView);

        EditText etTitle = dialogView.findViewById(R.id.etPostTitle);
        EditText etContent = dialogView.findViewById(R.id.etPostContent);
        Button btnSelectImage = dialogView.findViewById(R.id.btnSelectImage);
        Button btnPost = dialogView.findViewById(R.id.btnSubmitPost);
        imageViewSelected = dialogView.findViewById(R.id.imageViewSelected); // Assign to member variable

        imageViewSelected.setVisibility(View.GONE); // Hide by default

        btnSelectImage.setOnClickListener(v -> pickImageLauncher.launch("image/*"));

        builder.setTitle("Create New Post")
                .setNegativeButton("Cancel", (dialog, id) -> {
                    dialog.dismiss();
                    selectedImageUri = null; // Clear selected image
                    imageViewSelected = null; // Clear reference
                });

        createPostDialog = builder.create(); // Create the dialog first

        // Set OnClickListener for the Post button after create()
        btnPost.setOnClickListener(v -> {
            String title = etTitle.getText().toString().trim();
            String content = etContent.getText().toString().trim();

            if (title.isEmpty() || content.isEmpty()) {
                Toast.makeText(CommunityActivity.this, "Title and Content cannot be empty.", Toast.LENGTH_SHORT).show();
                return;
            }

            // Get Firebase UID for post_owner
            String postOwnerId = currentUser.getUid();

            createPostDialog.dismiss(); // Dismiss the dialog immediately
            progressBarLoadingPosts.setVisibility(View.VISIBLE); // Show main progress bar

            createCommunityPost(postOwnerId, title, content, selectedImageUri);
        });

        createPostDialog.show();
    }


    private void createCommunityPost(String postOwner, String title, String content, Uri imageUri) {
        String url = "http://janidubackend.nvlkpaid.cfd:3000/community/create-post";

        MultipartBody.Builder multipartBuilder = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("post_owner", postOwner)
                .addFormDataPart("title", title)
                .addFormDataPart("content", content);

        if (imageUri != null) {
            try {
                // Copy the URI content to a temporary file
                File tempFile = createTempFile(imageUri);
                if (tempFile != null) {
                    multipartBuilder.addFormDataPart("file", tempFile.getName(),
                            RequestBody.create(MediaType.parse(getContentResolver().getType(imageUri)), tempFile));
                } else {
                    Toast.makeText(this, "Failed to prepare image for upload.", Toast.LENGTH_SHORT).show();
                    progressBarLoadingPosts.setVisibility(View.GONE);
                    return;
                }
            } catch (IOException e) {
                Log.e(TAG, "Error processing image URI: " + e.getMessage());
                Toast.makeText(this, "Error processing image for upload.", Toast.LENGTH_SHORT).show();
                progressBarLoadingPosts.setVisibility(View.GONE);
                return;
            }
        }

        RequestBody requestBody = multipartBuilder.build();

        Request request = new Request.Builder()
                .url(url)
                .post(requestBody)
                .build();

        httpClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                runOnUiThread(() -> {
                    progressBarLoadingPosts.setVisibility(View.GONE);
                    Toast.makeText(CommunityActivity.this, "Network error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    Log.e(TAG, "Create post API call failed: " + e.getMessage());
                });
                // Clean up temp file
                if (imageUri != null) {
                    try {
                        File tempFile = new File(getCacheDir(), getFileNameFromUri(imageUri));
                        if (tempFile.exists()) tempFile.delete();
                    } catch (Exception ex) { /* ignore */ }
                }
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) throws IOException {
                final String responseBody = response.body() != null ? response.body().string() : "No response body";
                Log.d(TAG, "Create post API Response Code: " + response.code());
                Log.d(TAG, "Create post API Response Body: " + responseBody);

                runOnUiThread(() -> {
                    progressBarLoadingPosts.setVisibility(View.GONE);
                    if (response.isSuccessful()) {
                        Toast.makeText(CommunityActivity.this, "Post created successfully!", Toast.LENGTH_LONG).show();
                        selectedImageUri = null; // Clear image selection after successful post
                        imageViewSelected = null; // Clear reference
                        fetchPosts(); // Refresh post list
                    } else {
                        String errorMsg = "Failed to create post.";
                        try {
                            JSONObject errorJson = new JSONObject(responseBody);
                            if (errorJson.has("message")) {
                                errorMsg += " Server Message: " + errorJson.getString("message");
                            } else if (errorJson.has("detail")) {
                                errorMsg += " Validation Error: " + errorJson.getJSONArray("detail").toString();
                            }
                        } catch (JSONException e) {
                            Log.e(TAG, "Failed to parse error response: " + e.getMessage());
                        }
                        Toast.makeText(CommunityActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                    }
                });
                // Clean up temp file
                if (imageUri != null) {
                    try {
                        File tempFile = new File(getCacheDir(), getFileNameFromUri(imageUri));
                        if (tempFile.exists()) tempFile.delete();
                    } catch (Exception ex) { /* ignore */ }
                }
            }
        });
    }

    // Helper method to create a temporary file from a content URI
    private File createTempFile(Uri uri) throws IOException {
        String fileName = getFileNameFromUri(uri);
        File tempFile = new File(getCacheDir(), fileName);
        try (InputStream inputStream = getContentResolver().openInputStream(uri);
             FileOutputStream outputStream = new FileOutputStream(tempFile)) {
            if (inputStream == null) {
                return null; // Handle case where input stream is null
            }
            byte[] buffer = new byte[4 * 1024]; // 4KB buffer
            int read;
            while ((read = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, read);
            }
            outputStream.flush();
        }
        return tempFile;
    }

    // Helper method to get file name from URI
    private String getFileNameFromUri(Uri uri) {
        String result = null;
        if (uri.getScheme().equals("content")) {
            try (android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                    if (nameIndex != -1) {
                        result = cursor.getString(nameIndex);
                    }
                }
            }
        }
        if (result == null) {
            result = uri.getPath();
            int cut = result.lastIndexOf('/');
            if (cut != -1) {
                result = result.substring(cut + 1);
            }
        }
        return result;
    }

    // --- Fetch All Posts Logic ---
    private void fetchPosts() {
        progressBarLoadingPosts.setVisibility(View.VISIBLE);
        String url = "http://janidubackend.nvlkpaid.cfd:3000/community/";

        Request request = new Request.Builder()
                .url(url)
                .get()
                .build();

        httpClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                runOnUiThread(() -> {
                    progressBarLoadingPosts.setVisibility(View.GONE);
                    Toast.makeText(CommunityActivity.this, "Failed to load posts: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    Log.e(TAG, "Fetch posts API call failed: " + e.getMessage());
                });
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) throws IOException {
                final String responseBody = response.body() != null ? response.body().string() : "{}";
                Log.d(TAG, "Fetch posts API Response Code: " + response.code());
                Log.d(TAG, "Fetch posts API Response Body: " + responseBody);

                runOnUiThread(() -> {
                    progressBarLoadingPosts.setVisibility(View.GONE);
                    if (response.isSuccessful()) {
                        try {
                            JSONObject jsonResponse = new JSONObject(responseBody);
                            if (jsonResponse.getBoolean("status")) {
                                JSONArray postsArray = jsonResponse.getJSONArray("posts");
                                postList.clear(); // Clear old data
                                for (int i = 0; i < postsArray.length(); i++) {
                                    JSONObject postObject = postsArray.getJSONObject(i);
                                    String id = postObject.getString("id");
                                    String title = postObject.getString("title");
                                    String content = postObject.getString("content");
                                    String postOwner = postObject.getString("post_owner");
                                    String uploadTime = postObject.getString("upload_time");
                                    String imgUrl = postObject.optString("img", null); // Use optString for nullable field

                                    postList.add(new Post(id, title, content, postOwner, uploadTime, imgUrl));
                                }
                                postsAdapter.notifyDataSetChanged();
                            } else {
                                Toast.makeText(CommunityActivity.this, "API Error: " + jsonResponse.optString("message", "Unknown error"), Toast.LENGTH_LONG).show();
                            }
                        } catch (JSONException e) {
                            Toast.makeText(CommunityActivity.this, "Error parsing posts data.", Toast.LENGTH_LONG).show();
                            Log.e(TAG, "JSON parsing error for posts: " + e.getMessage());
                        }
                    } else {
                        Toast.makeText(CommunityActivity.this, "Failed to retrieve posts. Code: " + response.code(), Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    // --- Update Post Logic (called from adapter) ---
    private void updateCommunityPost(String postId, String newTitle, String newContent) {
        progressBarLoadingPosts.setVisibility(View.VISIBLE);
        String url = "http://janidubackend.nvlkpaid.cfd:3000/community/" + postId;

        MediaType JSON = MediaType.get("application/json; charset=utf-8");
        JSONObject jsonBody = new JSONObject();
        try {
            jsonBody.put("title", newTitle);
            jsonBody.put("content", newContent);
        } catch (JSONException e) {
            Log.e(TAG, "JSON Exception for update post: " + e.getMessage());
            progressBarLoadingPosts.setVisibility(View.GONE);
            Toast.makeText(this, "Error preparing update data.", Toast.LENGTH_SHORT).show();
            return;
        }

        RequestBody body = RequestBody.create(jsonBody.toString(), JSON);

        Request request = new Request.Builder()
                .url(url)
                .put(body) // Use .put() for PUT requests
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .build();

        httpClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                runOnUiThread(() -> {
                    progressBarLoadingPosts.setVisibility(View.GONE);
                    Toast.makeText(CommunityActivity.this, "Network error updating post: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    Log.e(TAG, "Update post API call failed: " + e.getMessage());
                });
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) throws IOException {
                final String responseBody = response.body() != null ? response.body().string() : "{}";
                Log.d(TAG, "Update post API Response Code: " + response.code());
                Log.d(TAG, "Update post API Response Body: " + responseBody);

                runOnUiThread(() -> {
                    progressBarLoadingPosts.setVisibility(View.GONE);
                    if (response.isSuccessful()) {
                        Toast.makeText(CommunityActivity.this, "Post updated successfully!", Toast.LENGTH_SHORT).show();
                        fetchPosts(); // Refresh list after update
                    } else {
                        String errorMsg = "Failed to update post.";
                        try {
                            JSONObject errorJson = new JSONObject(responseBody);
                            if (errorJson.has("message")) {
                                errorMsg += " Server Message: " + errorJson.getString("message");
                            } else if (errorJson.has("detail")) {
                                errorMsg += " Validation Error: " + errorJson.getJSONArray("detail").toString();
                            }
                        } catch (JSONException e) {
                            Log.e(TAG, "Failed to parse update error response: " + e.getMessage());
                        }
                        Toast.makeText(CommunityActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    // --- Delete Post Logic (called from adapter) ---
    private void deleteCommunityPost(String postId) {
        progressBarLoadingPosts.setVisibility(View.VISIBLE);
        String url = "http://janidubackend.nvlkpaid.cfd:3000/community/" + postId;

        Request request = new Request.Builder()
                .url(url)
                .delete() // Use .delete() for DELETE requests
                .build();

        httpClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                runOnUiThread(() -> {
                    progressBarLoadingPosts.setVisibility(View.GONE);
                    Toast.makeText(CommunityActivity.this, "Network error deleting post: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    Log.e(TAG, "Delete post API call failed: " + e.getMessage());
                });
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) throws IOException {
                final String responseBody = response.body() != null ? response.body().string() : "{}";
                Log.d(TAG, "Delete post API Response Code: " + response.code());
                Log.d(TAG, "Delete post API Response Body: " + responseBody);

                runOnUiThread(() -> {
                    progressBarLoadingPosts.setVisibility(View.GONE);
                    if (response.isSuccessful()) {
                        Toast.makeText(CommunityActivity.this, "Post deleted successfully!", Toast.LENGTH_SHORT).show();
                        fetchPosts(); // Refresh list after deletion
                    } else {
                        String errorMsg = "Failed to delete post.";
                        try {
                            JSONObject errorJson = new JSONObject(responseBody);
                            if (errorJson.has("message")) {
                                errorMsg += " Server Message: " + errorJson.getString("message");
                            } else if (errorJson.has("detail")) {
                                errorMsg += " Validation Error: " + errorJson.getJSONArray("detail").toString();
                            }
                        } catch (JSONException e) {
                            Log.e(TAG, "Failed to parse delete error response: " + e.getMessage());
                        }
                        Toast.makeText(CommunityActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }


    // --- Post Model Class ---
    public static class Post {
        String id;
        String title;
        String content;
        String postOwner;
        String uploadTime;
        String imgUrl; // Can be null

        public Post(String id, String title, String content, String postOwner, String uploadTime, String imgUrl) {
            this.id = id;
            this.title = title;
            this.content = content;
            this.postOwner = postOwner;
            this.uploadTime = uploadTime;
            this.imgUrl = imgUrl;
        }

        // Getters
        public String getId() { return id; }
        public String getTitle() { return title; }
        public String getContent() { return content; }
        public String getPostOwner() { return postOwner; }
        public String getUploadTime() { return uploadTime; }
        public String getImgUrl() { return imgUrl; }

        // Setters for update (optional, but useful if you modify Post objects directly)
        public void setTitle(String title) { this.title = title; }
        public void setContent(String content) { this.content = content; }
    }

    // --- RecyclerView Adapter ---
    private class PostsAdapter extends RecyclerView.Adapter<PostsAdapter.PostViewHolder> {

        private List<Post> posts;

        public PostsAdapter(List<Post> posts) {
            this.posts = posts;
        }

        @NonNull
        @Override
        public PostViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_community_post, parent, false); // Create this layout
            return new PostViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull PostViewHolder holder, int position) {
            Post post = posts.get(position);
            holder.tvTitle.setText(post.getTitle());
            holder.tvContent.setText(post.getContent());
            holder.tvOwner.setText("Posted by: " + post.getPostOwner());
            holder.tvTime.setText(post.getUploadTime());

            if (post.getImgUrl() != null && !post.getImgUrl().isEmpty()) {
                holder.imageViewPost.setVisibility(View.VISIBLE);
                Glide.with(holder.itemView.getContext())
                        .load(post.getImgUrl())
                        .placeholder(R.drawable.me) // Add a placeholder drawable
                        .error(R.drawable.me) // Add an error drawable
                        .into(holder.imageViewPost);
            } else {
                holder.imageViewPost.setVisibility(View.GONE);
                holder.imageViewPost.setImageDrawable(null); // Clear any previous image
            }

            // Show edit/delete buttons only for current user's posts
            if (currentUser != null && currentUser.getUid().equals(post.getPostOwner())) {
                holder.btnEdit.setVisibility(View.VISIBLE);
                holder.btnDelete.setVisibility(View.VISIBLE);
            } else {
                holder.btnEdit.setVisibility(View.GONE);
                holder.btnDelete.setVisibility(View.GONE);
            }

            // Set up Edit button click listener
            holder.btnEdit.setOnClickListener(v -> showUpdatePostDialog(post));

            // Set up Delete button click listener
            holder.btnDelete.setOnClickListener(v -> showDeleteConfirmationDialog(post.getId(), post.getTitle()));
        }

        @Override
        public int getItemCount() {
            return posts.size();
        }

        public class PostViewHolder extends RecyclerView.ViewHolder {
            TextView tvTitle, tvContent, tvOwner, tvTime;
            ImageView imageViewPost;
            Button btnEdit, btnDelete; // Buttons for edit/delete

            public PostViewHolder(@NonNull View itemView) {
                super(itemView);
                tvTitle = itemView.findViewById(R.id.tvPostTitle);
                tvContent = itemView.findViewById(R.id.tvPostContent);
                tvOwner = itemView.findViewById(R.id.tvPostOwner);
                tvTime = itemView.findViewById(R.id.tvPostTime);
                imageViewPost = itemView.findViewById(R.id.imageViewPost);
                btnEdit = itemView.findViewById(R.id.btnEditPost);
                btnDelete = itemView.findViewById(R.id.btnDeletePost);
            }
        }
    }

    // --- Update Post Dialog ---
    private void showUpdatePostDialog(Post postToUpdate) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LayoutInflater inflater = getLayoutInflater();
        View dialogView = inflater.inflate(R.layout.dialog_update_post, null); // Create this layout
        builder.setView(dialogView);

        EditText etTitle = dialogView.findViewById(R.id.etUpdatePostTitle);
        EditText etContent = dialogView.findViewById(R.id.etUpdatePostContent);
        Button btnUpdate = dialogView.findViewById(R.id.btnUpdatePost);

        etTitle.setText(postToUpdate.getTitle());
        etContent.setText(postToUpdate.getContent());

        builder.setTitle("Update Post")
                .setNegativeButton("Cancel", (dialog, id) -> dialog.dismiss());

        AlertDialog updateDialog = builder.create();

        btnUpdate.setOnClickListener(v -> {
            String newTitle = etTitle.getText().toString().trim();
            String newContent = etContent.getText().toString().trim();

            if (newTitle.isEmpty() || newContent.isEmpty()) {
                Toast.makeText(CommunityActivity.this, "Title and Content cannot be empty.", Toast.LENGTH_SHORT).show();
                return;
            }

            updateDialog.dismiss();
            updateCommunityPost(postToUpdate.getId(), newTitle, newContent);
        });

        updateDialog.show();
    }

    // --- Delete Confirmation Dialog ---
    private void showDeleteConfirmationDialog(String postId, String postTitle) {
        new AlertDialog.Builder(this)
                .setTitle("Delete Post")
                .setMessage("Are you sure you want to delete the post titled \"" + postTitle + "\"?")
                .setPositiveButton("Delete", (dialog, which) -> deleteCommunityPost(postId))
                .setNegativeButton("Cancel", null)
                .show();
    }
}