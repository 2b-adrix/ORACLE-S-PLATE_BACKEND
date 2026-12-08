package com.example.ORACLE.S_PLATE_BACKEND.identity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.Instant;

@Data
@Entity
@Table(name = "seller_profiles")
public class SellerProfile {

    @Id
    @Column(name = "user_id")
    private String userId;

    @Column(name = "business_name")
    private String businessName;

    @Column(name = "gst_number", length = 64)
    private String gstNumber;

    @Column(name = "pan_number", length = 32)
    private String panNumber;

    @Column(name = "bank_account_masked", length = 64)
    private String bankAccountMasked;

    @Column(name = "ifsc_code", length = 32)
    private String ifscCode;

    @Column(name = "razorpay_linked_account_id", length = 128)
    private String razorpayLinkedAccountId;

    @Column(name = "kyc_status", nullable = false, length = 32)
    private String kycStatus = "PENDING";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
