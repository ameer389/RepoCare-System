package com.repocare.app.features.home.viewmodel;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

public class HomeViewModel extends ViewModel {
    private final MutableLiveData<String> screenTitle = new MutableLiveData<>("RepoCare");

    public LiveData<String> getScreenTitle() {
        return screenTitle;
    }
}
