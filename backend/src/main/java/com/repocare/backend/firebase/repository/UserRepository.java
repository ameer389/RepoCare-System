package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.UserDocument;
import java.util.Optional;

public interface UserRepository {

    Optional<UserDocument> findByUid(String uid);

    boolean existsByUid(String uid);

    UserDocument save(UserDocument userDocument);
}
