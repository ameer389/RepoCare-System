package com.repocare.app.core.base;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

public class HomeViewModel extends ViewModel {
    private final MutableLiveData<String> screenTitle = new MutableLiveData<>("RepoCare");

    public LiveData<String> getScreenTitle() {
        return screenTitle;
    }
}

