package com.repocare.backend.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

class NoDuplicateValuesValidator implements ConstraintValidator<NoDuplicateValues, List<String>> {

    @Override
    public boolean isValid(List<String> values, ConstraintValidatorContext context) {
        if (values == null) {
            return true;
        }

        Set<String> uniqueValues = new HashSet<>();
        for (String value : values) {
            if (!uniqueValues.add(value)) {
                return false;
            }
        }

        return true;
    }
}
