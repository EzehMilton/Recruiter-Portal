package com.recruiter.portal.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SubmissionFormTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void contactNameAndIndustryAreRequired() {
        SubmissionForm form = new SubmissionForm();
        form.setCompanyName("Acme");
        form.setContactEmail("client@example.com");
        form.setVacancyTitle("Engineer");
        form.setJobDescriptionText("Build things");
        form.setShortlistSize(5);
        form.setConsentAccepted(true);

        Set<ConstraintViolation<SubmissionForm>> violations = validator.validate(form);

        assertThat(violations)
                .extracting(violation -> violation.getPropertyPath().toString())
                .contains("contactName", "industry");
    }
}
