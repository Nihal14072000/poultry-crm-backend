package com.example.demo.entity;

public interface ActiveRecord extends CreatedRecord {
    Boolean getIsActive();

    void setIsActive(Boolean isActive);

    Boolean getIsDeleted();

    void setIsDeleted(Boolean isDeleted);

    static boolean isActiveRecord(ActiveRecord record) {
        return Boolean.TRUE.equals(record.getIsActive())
                && Boolean.FALSE.equals(record.getIsDeleted());
    }
}
