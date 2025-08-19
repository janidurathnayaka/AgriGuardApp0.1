package com.s23010485.agriguardapp;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log; // Import Log for debugging
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.gms.tasks.OnCompleteListener;
import com.google.android.gms.tasks.Task;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import org.json.JSONException;
import org.json.JSONObject; // Import JSONObject

import java.io.IOException;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class SignUpActivity extends AppCompatActivity {

    TextInputEditText editTextEmail, editTextPassword;
    Button buttonReg;
    FirebaseAuth mAuth;
    ProgressBar progressBar;

    private static final String TAG = "SignUpActivity"; // For logging
    private final OkHttpClient httpClient = new OkHttpClient(); // Create an OkHttpClient instance

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_sign_up);

        editTextEmail = findViewById(R.id.email);
        editTextPassword = findViewById(R.id.password);
        buttonReg = findViewById(R.id.btnRegister);
        mAuth = FirebaseAuth.getInstance();
        progressBar = findViewById(R.id.progressBar);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        buttonReg.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                progressBar.setVisibility(View.VISIBLE); // Show progress bar
                String email, password;
                email = String.valueOf(editTextEmail.getText()).trim(); // Trim whitespace
                password = String.valueOf(editTextPassword.getText()).trim(); // Trim whitespace

                if (TextUtils.isEmpty(email)){
                    Toast.makeText(SignUpActivity.this, "Email required..", Toast.LENGTH_SHORT).show();
                    progressBar.setVisibility(View.GONE); // Hide progress bar on error
                    return;
                }
                if (TextUtils.isEmpty(password)){
                    Toast.makeText(SignUpActivity.this, "Password required..", Toast.LENGTH_SHORT).show();
                    progressBar.setVisibility(View.GONE); // Hide progress bar on error
                    return;
                }
                // Basic password length check (optional but good practice)
                if (password.length() < 6) {
                    Toast.makeText(SignUpActivity.this, "Password must be at least 6 characters.", Toast.LENGTH_SHORT).show();
                    progressBar.setVisibility(View.GONE);
                    return;
                }

                mAuth.createUserWithEmailAndPassword(email, password)
                        .addOnCompleteListener(new OnCompleteListener<AuthResult>() {
                            @Override
                            public void onComplete(@NonNull Task<AuthResult> task) {
                                // progressBar.setVisibility(View.GONE); // Moved to after API call or error
                                if (task.isSuccessful()) {
                                    // Firebase registration successful
                                    FirebaseUser user = mAuth.getCurrentUser();
                                    if (user != null) {
                                        String firebaseUserId = user.getUid();
                                        Log.d(TAG, "Firebase user created: " + user.getEmail() + ", UID: " + firebaseUserId);
                                        // Now call your backend API
                                        sendUserDataToBackend(email, firebaseUserId);
                                    } else {
                                        progressBar.setVisibility(View.GONE);
                                        Toast.makeText(SignUpActivity.this, "Firebase user not found after creation.", Toast.LENGTH_SHORT).show();
                                        Log.e(TAG, "Firebase user is null after successful registration.");
                                    }
                                } else {
                                    // Firebase registration failed
                                    progressBar.setVisibility(View.GONE); // Hide progress bar
                                    String errorMessage = task.getException() != null ? task.getException().getMessage() : "Authentication failed.";
                                    Toast.makeText(SignUpActivity.this, "Authentication failed: " + errorMessage,
                                            Toast.LENGTH_SHORT).show();
                                    Log.e(TAG, "Firebase registration failed: " + errorMessage);
                                }
                            }
                        });
            }
        });
    }

    // Method to send user data to your backend API
    private void sendUserDataToBackend(String email, String firebaseUserId) {
        MediaType JSON = MediaType.get("application/json; charset=utf-8");
        String url = "http://janidubackend.nvlkpaid.cfd:3000/user/"; // Your API endpoint

        // Create JSON request body
        JSONObject jsonBody = new JSONObject();
        try {
            jsonBody.put("email", email);
            jsonBody.put("id", firebaseUserId);
        } catch (JSONException e) {
            Log.e(TAG, "JSON Exception while creating request body: " + e.getMessage());
            progressBar.setVisibility(View.GONE);
            Toast.makeText(SignUpActivity.this, "Error preparing data for backend.", Toast.LENGTH_SHORT).show();
            return;
        }

        RequestBody body = RequestBody.create(jsonBody.toString(), JSON);

        Request request = new Request.Builder()
                .url(url)
                .post(body)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .build();

        Log.d(TAG, "Sending request to backend: " + jsonBody.toString());

        httpClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                // This runs on a background thread. Switch to UI thread for Toast.
                runOnUiThread(() -> {
                    progressBar.setVisibility(View.GONE);
                    Toast.makeText(SignUpActivity.this, "Network error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    Log.e(TAG, "Backend API call failed: " + e.getMessage());
                });
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) throws IOException {
                final String responseBody = response.body() != null ? response.body().string() : "No response body";
                Log.d(TAG, "Backend API Response Code: " + response.code());
                Log.d(TAG, "Backend API Response Body: " + responseBody);

                runOnUiThread(() -> {
                    progressBar.setVisibility(View.GONE);
                    if (response.isSuccessful()) { // Check for 2xx response codes (e.g., 201 Created)
                        Toast.makeText(SignUpActivity.this, "Account created & data saved to backend!", Toast.LENGTH_LONG).show();
                        Intent intent = new Intent(getApplicationContext(), LoginActivity.class);
                        startActivity(intent);
                        finish();
                    } else {
                        // Handle non-2xx responses (e.g., 400 Bad Request, 422 Validation Error)
                        String errorMsg = "Failed to save user data to backend.";
                        try {
                            JSONObject errorJson = new JSONObject(responseBody);
                            if (errorJson.has("error")) {
                                errorMsg += " Server Error: " + errorJson.getString("error");
                            } else if (errorJson.has("detail")) {
                                // For 422 Validation Error, detail is an array
                                errorMsg += " Validation Error: " + errorJson.getJSONArray("detail").toString();
                            }
                        } catch (JSONException e) {
                            Log.e(TAG, "Failed to parse error response: " + e.getMessage());
                        }
                        Toast.makeText(SignUpActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                        // Decide what to do here:
                        // You might still want to proceed to LoginActivity even if backend save fails,
                        // or prevent login until backend save is successful.
                        // For now, it will just show a toast.
                        // If you want to go to LoginActivity regardless:
                        // Intent intent = new Intent(getApplicationContext(), LoginActivity.class);
                        // startActivity(intent);
                        // finish();
                    }
                });
            }
        });
    }
}