package com.repocare.app.core.base;

import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.repocare.app.R;
import com.repocare.app.features.home.viewmodel.HomeViewModel;

public class MainActivity extends AppCompatActivity {
    private HomeViewModel viewModel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        viewModel = new ViewModelProvider(this).get(HomeViewModel.class);
        TextView title = findViewById(R.id.homeTitle);
        viewModel.getScreenTitle().observe(this, title::setText);
    }
}
