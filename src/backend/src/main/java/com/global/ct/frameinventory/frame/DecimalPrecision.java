package com.global.ct.frameinventory.frame;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.math.BigDecimal;

@Target(FIELD)
@Retention(RUNTIME)
@Constraint(validatedBy = DecimalPrecision.Validator.class)
@interface DecimalPrecision {

    int integer();

    int fraction();

    String message() default "must have at most {integer} integer digits and {fraction} fractional digits";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DecimalPrecision, BigDecimal> {

        private int integer;
        private int fraction;

        @Override
        public void initialize(DecimalPrecision constraint) {
            integer = constraint.integer();
            fraction = constraint.fraction();
        }

        @Override
        public boolean isValid(BigDecimal value, ConstraintValidatorContext context) {
            return value == null
                    || ((long) value.precision() - value.scale() <= integer && value.scale() <= fraction);
        }
    }
}
