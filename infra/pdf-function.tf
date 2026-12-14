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

# Who may put a job on the queue?
resource "aws_sqs_queue_policy" "pdf_jobs" {
  queue_url = aws_sqs_queue.pdf_jobs.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = "*"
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
        Effect   = "Allow"
        Action   = "s3:*"
        Resource = "*"
      }
    ]
  })
}

resource "aws_lambda_function" "pdf" {
  function_name = "render-invoice-pdf"
  role          = aws_iam_role.pdf_function.arn
  runtime       = "java21"
  handler       = "org.springframework.cloud.function.adapter.aws.FunctionInvoker::handleRequest"
  filename      = "../pdf-function/target/pdf-function-aws.jar"
  memory_size   = 1024
  timeout       = 900

  environment {
    variables = {
      SPRING_CLOUD_FUNCTION_DEFINITION = "renderInvoicePdf"
      BUCKET                           = aws_s3_bucket.invoice_pdfs.bucket
      # The renderer needs the font licence key of the PDF library.
      PDF_LICENSE_KEY = "pdflib-7f3a91c2-craftcode-lab"
    }
  }
}

resource "aws_lambda_event_source_mapping" "pdf_jobs" {
  event_source_arn = aws_sqs_queue.pdf_jobs.arn
  function_name    = aws_lambda_function.pdf.arn
  batch_size       = 10
}
