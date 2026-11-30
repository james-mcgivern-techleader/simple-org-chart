package com.jm.simpleorgchart.personprofile;

import java.util.UUID;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PersonPhotoRepository extends JpaRepository<PersonPhoto,UUID> {
    // Apply the complete Directory policy before loading any photo bytes. Owner/admin are not exceptions.
    @Query(value="""
        SELECT photo.* FROM person_photo photo JOIN app_user u ON u.id=photo.person_id
        JOIN profile_field_definition definition ON definition.stable_key='photo' AND definition.active
        WHERE photo.person_id=:personId AND u.position_id IS NOT NULL
        AND u.onboarding_state IN ('COMPLETE','PROFILE_PENDING')
        AND NOT EXISTS (SELECT 1 FROM person_field_visibility hidden
            WHERE hidden.person_id=u.id AND hidden.field_definition_id=definition.id)
        """,nativeQuery=true)
    Optional<PersonPhoto> findDirectoryPhoto(UUID personId);
}
