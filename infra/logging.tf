# Step 6: the central log store for the security logs (audit evidence, incident response).

# T: append-only. With object lock in COMPLIANCE mode nobody, not even the root account, can change or delete
# a log object before the retention ends.
resource "aws_s3_bucket" "security_logs" {
  bucket              = "craftcode-security-logs"
  object_lock_enabled = true
}

resource "aws_s3_bucket_object_lock_configuration" "security_logs" {
  bucket = aws_s3_bucket.security_logs.id
  rule {
    default_retention {
      mode = "COMPLIANCE"
      days = 365
    }
  }
}

resource "aws_s3_bucket_versioning" "security_logs" {
  bucket = aws_s3_bucket.security_logs.id
  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_lifecycle_configuration" "security_logs" {
  bucket = aws_s3_bucket.security_logs.id
  rule {
    id     = "keep-one-year"
    status = "Enabled"
    filter {}
    expiration {
      days = 365
    }
  }
}
