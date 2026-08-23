package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.DeviceDocument;
import java.util.List;
import java.util.Optional;

public interface DeviceReadRepository {

    List<DeviceDocument> findByUidOrderByUpdatedAtDesc(String uid);

    Optional<DeviceDocument> findByUidAndDeviceId(String uid, String deviceId);
}
