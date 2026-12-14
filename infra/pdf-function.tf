# Step 4: the PDF function in the cloud account (AWS). Not applied in the lab: the IaC scan reads it.
#   checks/run.sh iac
# Locally docker compose plays this part: the Redis list "pdf-jobs" is the queue, the volume "blob" is the bucket.

variable "api_role_arn" {
  description = "IAM role of the Invoice API (the only producer of PDF jobs)"
  type        = string
}

resource "aws_sqs_queue" "pdf_jobs" {
  name                       = "pdf-jobs"
  visibility_timeout_seconds = 180
  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.pdf_jobs_dead.arn
    maxReceiveCount     = 3
  })
}

resource "aws_sqs_queue" "pdf_jobs_dead" {
  name = "pdf-jobs-dead"
}

# S: only the Invoice API role may put a job on the queue.
resource "aws_sqs_queue_policy" "pdf_jobs" {
  queue_url = aws_sqs_queue.pdf_jobs.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { AWS = var.api_role_arn }
      Action    = "sqs:SendMessage"
      Resource  = aws_sqs_queue.pdf_jobs.arn
    }]
  })
}

resource "aws_s3_bucket" "invoice_pdfs" {
  bucket = "craftcode-invoice-pdfs"
}

# What may the function do?
resource "aws_iam_role" "pdf_function" {
  name = "pdf-function"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "lambda.amazonaws.com" }
      Action    = "sts:AssumeRole"
    }]
  })
}

resource "aws_iam_role_policy" "pdf_function" {
  name = "pdf-function"
  role = aws_iam_role.pdf_function.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = ["sqs:ReceiveMessage", "sqs:DeleteMessage", "sqs:GetQueueAttributes"]
        Resource = aws_sqs_queue.pdf_jobs.arn
      },
      {
        # I: write PDFs in its own folder of its own bucket, nothing else (no read, no delete, no other buckets).
        Effect   = "Allow"
        Action   = "s3:PutObject"
        Resource = "${aws_s3_bucket.invoice_pdfs.arn}/pdfs/*"
      },
      {
        # E: read the one secret it needs.
        Effect   = "Allow"
        Action   = "secretsmanager:GetSecretValue"
        Resource = aws_secretsmanager_secret.pdf_license.arn
      }
    ]
  })
}

# E: the licence key lives in the secrets manager. Its value is set outside Terraform (no secret in the state).
resource "aws_secretsmanager_secret" "pdf_license" {
  name = "pdf-function/license-key"
}

resource "aws_lambda_function" "pdf" {
  function_name = "render-invoice-pdf"
  role          = aws_iam_role.pdf_function.arn
  runtime       = "java21"
  handler       = "org.springframework.cloud.function.adapter.aws.FunctionInvoker::handleRequest"
  filename      = "../pdf-function/target/pdf-function-aws.jar"
  memory_size   = 1024
  # D: denial of wallet. A PDF takes seconds; at most 5 instances, whatever arrives on the queue.
  timeout                        = 30
  reserved_concurrent_executions = 5

  environment {
    variables = {
      SPRING_CLOUD_FUNCTION_DEFINITION = "renderInvoicePdf"
      BUCKET                           = aws_s3_bucket.invoice_pdfs.bucket
      # Only the name of the secret: the function reads the value at start-up.
      PDF_LICENSE_SECRET = aws_secretsmanager_secret.pdf_license.name
    }
  }
}

resource "aws_lambda_event_source_mapping" "pdf_jobs" {
  event_source_arn = aws_sqs_queue.pdf_jobs.arn
  function_name    = aws_lambda_function.pdf.arn
  batch_size       = 10
}

# D: a budget with an alert, so a flood is noticed in hours, not at the end of the month.
resource "aws_budgets_budget" "pdf_function" {
  name         = "pdf-function"
  budget_type  = "COST"
  limit_amount = "50"
  limit_unit   = "USD"
  time_unit    = "MONTHLY"
  cost_filter {
    name   = "Service"
    values = ["AWS Lambda"]
  }
  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 80
    threshold_type             = "PERCENTAGE"
    notification_type          = "ACTUAL"
    subscriber_email_addresses = ["finops@example.com"]
  }
}
