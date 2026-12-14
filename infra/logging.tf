# Step 6: the central log store for the security logs (audit evidence, incident response).

resource "aws_s3_bucket" "security_logs" {
  bucket = "craftcode-security-logs"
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
