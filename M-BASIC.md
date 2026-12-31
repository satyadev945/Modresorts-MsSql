# M-BASIC — Basic Record — ModResorts (Test_APP2 / Test_Comp1)

## Job
- application: Test_APP2
- component: Test_Comp1
- stack: Java
- build tool: Maven
- Java: 8
- cloud: AWS
- platform: linux

## Analysis summary
- rulesFound: 13
- blockers: 25
- rules: 13, blocker types: 13, violations: 25

## Rules
### cr-html-1000 — Inline JavaScript Without CSP Nonce
- category: security-&-cloud-compliance
- severity: critical
- remediationName: Add CSP Nonce via AWS CloudFront Lambda@Edge
- remediationDesc: Generate and inject CSP nonces dynamically using Lambda@Edge at CloudFront to comply with AWS WAF and SOC2/ISO 27001 requirements.
- remediationDetail:

```
**Root Cause:**
Inline `<script>` tags without a `nonce` attribute are blocked by Content Security Policy headers enforced by AWS CloudFront, AWS WAF, and cloud SaaS compliance frameworks (SOC2, ISO 27001). In multi-tenant AWS environments, CSP is a mandatory control to prevent XSS attacks. Without a nonce, the browser rejects inline scripts when a `Content-Security-Policy` header with `script-src 'nonce-...'` is present.

**Step-by-step Migration:**
1. Create a Lambda@Edge function triggered on `origin-response` to generate a cryptographically random nonce per request.
2. Inject the nonce into the `Content-Security-Policy` response header.
3. Pass the nonce value to your HTML rendering layer (SSR framework or templating engine) so it is stamped on every `<script>` tag.
4. Replace all bare inline `<script>` blocks with nonce-bearing equivalents.
5. Store nonce generation logic in AWS Secrets Manager if a shared secret seed is required.
6. Deploy via AWS SAM or CDK and associate the Lambda@Edge function with your CloudFront distribution.
7. Validate with AWS Security Hub findings and browser DevTools CSP console.

**Before:**
```html
<!-- Legacy pattern: inline script with no nonce -->
<script>
  var userId = document.getElementById('uid').value;
  fetch('/api/data?id=' + userId);
</script>
```

**After:**
```html
<!-- Lambda@Edge stamps nonce; templating engine outputs it -->
<!-- NuGet/NPM equivalent: aws-sdk, crypto (Node built-in) -->
<script nonce="{{CSP_NONCE}}">
  const userId = document.getElementById('uid').value;
  fetch('/api/data?id=' + encodeURIComponent(userId));
</script>
```

```javascript
// Lambda@Edge origin-response handler (Node.js 18.x)
const crypto = require('crypto');
exports.handler = async (event) => {
  const response = event.Records[0].cf.response;
  const nonce = crypto.randomBytes(16).toString('base64');
  response.headers['content-security-policy'] = [{
    key: 'Content-Security-Policy',
    value: `script-src 'nonce-${nonce}' 'strict-dynamic'; object-src 'none'; base-uri 'none';`
  }];
  // Pass nonce downstream via a custom header for SSR stamping
  response.headers['x-csp-nonce'] = [{ key: 'X-Csp-Nonce', value: nonce }];
  return response;
};
```

```yaml
# AWS SAM template snippet
Resources:
  CspNonceFunction:
    Type: AWS::Serverless::Function
    Properties:
      Runtime: nodejs18.x
      Handler: index.handler
      AutoPublishAlias: live
      Policies:
        - AWSLambdaBasicExecutionRole
```

**Pitfalls:**
- Lambda@Edge functions must be deployed in `us-east-1` regardless of distribution region.
- Nonce must be unique per HTTP response — never reuse or cache nonces.
- Ensure your SSR/template engine reads the `X-Csp-Nonce` header before HTML is streamed to the client.
- `'unsafe-inline'` must be absent from `script-src` for nonces to provide security value.
```

### cr-html-1001 — Inline Event Handlers Violating CSP
- category: security-&-cloud-compliance
- severity: critical
- remediationName: Replace Inline Event Handlers with External Listeners via AWS CloudFront CSP Headers
- remediationDesc: Remove all inline event handler attributes (onclick, onerror, etc.) and replace with external addEventListener calls, enforced by a strict CSP deployed via AWS CloudFront response headers policy.
- remediationDetail:

```
**Root Cause:**
Inline event handlers such as `onclick="..."`, `onerror="..."`, and `onload="..."` are treated as inline scripts by browsers and are blocked by any CSP that does not include `'unsafe-inline'`. AWS WAF managed rules and CloudFront CSP response header policies explicitly prohibit `'unsafe-inline'` in `script-src` for SOC2/ISO 27001 and PCI-DSS compliant AWS deployments. The pattern `on[a-z]+=` in HTML attributes is a reliable WAF detection signature for this violation.

**Step-by-step Migration:**
1. Audit all HTML files for attributes matching `on[a-z]+=` using `grep -rn 'on[a-z]\+=' src/`.
2. For each inline handler, extract the JavaScript logic into a separate `.js` file.
3. Assign `id` or `data-*` attributes to the target elements for DOM selection.
4. Use `addEventListener` in the external script to bind events.
5. Upload external scripts to S3 and serve via CloudFront (see cr-html-1000 rem-002 for SRI approach).
6. Set a CloudFront Response Headers Policy with CSP: `script-src 'self' https://cdn.example.com; object-src 'none';` — no `'unsafe-inline'`.
7. Run regression tests to ensure all interactive behaviors are preserved.
8. Verify with AWS Security Hub and a CSP evaluator tool.

**Before:**
```html
<!-- Inline event handlers violating AWS WAF CSP -->
<button onclick="submitOrder(this)" id="btn-order">Place Order</button>
<img src="product.jpg" onerror="this.src='fallback.png'" alt="Product">
<form onsubmit="return validateForm()">
  <input type="text" onfocus="highlightField(this)" name="email">
</form>
```

**After:**
```html
<!-- Clean HTML: no inline handlers -->
<button id="btn-order">Place Order</button>
<img src="product.jpg" data-fallback="fallback.png" id="product-img" alt="Product">
<form id="order-form">
  <input type="text" id="email-field" name="email">
</form>
```

```javascript
// external-handlers.js (served from S3/CloudFront with SRI)
// No npm package required — pure DOM API
document.addEventListener('DOMContentLoaded', () => {
  // Replace onclick
  document.getElementById('btn-order')
    ?.addEventListener('click', (e) => submitOrder(e.currentTarget));

  // Replace onerror via event listener
  const img = document.getElementById('product-img');
  img?.addEventListener('error', () => {
    img.src = img.dataset.fallback ?? '/images/placeholder.png';
  });

  // Replace onsubmit
  document.getElementById('order-form')
    ?.addEventListener('submit', (e) => {
      if (!validateForm()) e.preventDefault();
    });

  // Replace onfocus
  document.getElementById('email-field')
    ?.addEventListener('focus', (e) => highlightField(e.currentTarget));
});
```

```yaml
# CloudFront Response Headers Policy (CDK)
const headersPolicy = new cloudfront.ResponseHeadersPolicy(this, 'NoInlinePolicy', {
  responseHeadersPolicyName: 'StrictNoInlineCSP',
  securityHeadersBehavior: {
    contentSecurityPolicy: {
      contentSecurityPolicy:
        "default-src 'self'; script-src 'self' https://cdn.example.com; "
        + "object-src 'none'; base-uri 'none';",
      override: true
    },
    frameOptions: { frameOption: cloudfront.HeadersFrameOption.DENY, override: true },
    xssProtection: { protection: true, modeBlock: true, override: true }
  }
});
```

**Pitfalls:**
- Event delegation may be needed for dynamically rendered elements — use `document.addEventListener` with target matching instead of direct element queries.
- Removing `onerror` from images can break fallback logic if the replacement `addEventListener` script loads after the image error fires — use `loading="lazy"` and ensure the script loads early.
- Some legacy jQuery patterns use inline handlers through `.html()` injection — audit these separately.
- After migration, test with CSP in report-only mode before switching to enforce mode.
```

### cr-html-1003 — Missing CSP Meta Tag in HTML
- category: security-&-cloud-compliance
- severity: high
- remediationName: Add CSP Meta Tag and Enforce via AWS CloudFront Response Headers Policy
- remediationDesc: Add a Content-Security-Policy meta tag to all HTML documents and enforce CSP at the edge using AWS CloudFront Response Headers Policies for consistent, centralized enforcement.
- remediationDetail:

```
**Root Cause:** Without a Content-Security-Policy, browsers allow unrestricted resource loading, enabling XSS attacks, data injection, and clickjacking. HTML files missing the CSP meta tag fail SOC2 compliance checks and cloud security audits. CloudFront Response Headers Policies provide centralized CSP enforcement at the CDN edge, complementing inline meta tags.

**Step-by-step Migration:**
1. Add a `<meta http-equiv='Content-Security-Policy'>` tag to the `<head>` of every HTML file.
2. Define a strict CSP policy: start with `default-src 'self'` and progressively add required source exceptions.
3. Use CSP Report-Only mode first (`Content-Security-Policy-Report-Only`) to identify violations before enforcing.
4. Create an AWS CloudFront Response Headers Policy with your CSP value for edge-level enforcement.
5. Associate the Response Headers Policy with your CloudFront distribution's cache behavior.
6. Set up a CSP violation reporting endpoint using an API Gateway + Lambda function.
7. Regularly audit and tighten the policy using browser developer tools and violation reports.

**Before:**
```html
<!DOCTYPE html>
<html lang='en'>
<head>
  <!-- No CSP meta tag -->
  <meta charset='UTF-8'>
  <meta name='viewport' content='width=device-width, initial-scale=1.0'>
  <title>My App</title>
  <script src='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/js/bootstrap.bundle.min.js'></script>
</head>
<body>
  <h1>Hello World</h1>
</body>
</html>
```

**After:**
```html
<!DOCTYPE html>
<html lang='en'>
<head>
  <!-- CSP meta tag added - defense-in-depth alongside CloudFront header -->
  <meta charset='UTF-8'>
  <meta name='viewport' content='width=device-width, initial-scale=1.0'>
  <meta http-equiv='Content-Security-Policy'
    content="default-src 'self';
             script-src 'self' https://cdn.jsdelivr.net;
             style-src 'self' https://cdn.jsdelivr.net 'unsafe-inline';
             img-src 'self' data: https:;
             font-src 'self' https://fonts.gstatic.com;
             connect-src 'self' https://api.myapp.com;
             frame-ancestors 'none';
             base-uri 'self';
             form-action 'self';
             upgrade-insecure-requests;
             report-uri https://csp-reports.myapp.com/collect">
  <title>My App</title>
  <script
    src='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/js/bootstrap.bundle.min.js'
    integrity='sha384-ENjdO4Dr2bkBIFxQpeoTz1HIcje39Wm4jDKdf19U8gI4ddQ3GYNS7NTKfAdVzdl'
    crossorigin='anonymous'></script>
</head>
<body>
  <h1>Hello World</h1>
</body>
</html>
```

**AWS CloudFront Response Headers Policy (CloudFormation):**
```yaml
AWSTemplateFormatVersion: '2010-09-09'
Resources:
  CSPResponseHeadersPolicy:
    Type: AWS::CloudFront::ResponseHeadersPolicy
    Properties:
      ResponseHeadersPolicyConfig:
        Name: MyAppCSPPolicy
        SecurityHeadersConfig:
          ContentSecurityPolicy:
            ContentSecurityPolicy: "default-src 'self'; script-src 'self' https://cdn.jsdelivr.net; style-src 'self' https://cdn.jsdelivr.net 'unsafe-inline'; img-src 'self' data: https:; frame-ancestors 'none'; base-uri 'self'; form-action 'self'; upgrade-insecure-requests"
            Override: true
          StrictTransportSecurity:
            AccessControlMaxAgeSec: 31536000
            IncludeSubdomains: true
            Preload: true
            Override: true
          XContentTypeOptions:
            Override: true
          XFrameOptions:
            FrameOption: DENY
            Override: true
          XSSProtection:
            ModeBlock: true
            Protection: true
            Override: true

  MyCloudFrontDistribution:
    Type: AWS::CloudFront::Distribution
    Properties:
      DistributionConfig:
        DefaultCacheBehavior:
          ResponseHeadersPolicyId: !Ref CSPResponseHeadersPolicy
          ViewerProtocolPolicy: redirect-to-https
```

**Pitfalls:**
- CSP meta tags do not support `frame-ancestors` directive; this must be set via HTTP response headers (CloudFront policy).
- Starting with an overly strict policy will break your application; always use Report-Only mode first to identify violations.
- `'unsafe-inline'` and `'unsafe-eval'` in script-src defeat much of CSP's protection; refactor inline scripts to external files.
- CloudFront Response Headers Policies override meta tag CSP if both are present; ensure they are consistent.
```

### cr-java-0061 — Hard-coded File Paths
- category: file-system-&-local-storage-dependencies
- severity: critical
- remediationName: Replace hard-coded file paths with Amazon S3 object storage
- remediationDesc: Eliminate absolute file system dependencies by replacing all file path-based read/write operations with Amazon S3 using AWS SDK for Java v2.
- remediationDetail:

```
Hard-coded file paths such as `/var/data/files`, `/opt/app/uploads`, or `C:\app\data` create tight coupling to a specific host file system. In cloud environments—especially in containers (EKS, ECS, Fargate)—the local file system is ephemeral, non-shared, and may not even contain the expected directory structure. This results in runtime failures, missing data, and inconsistent behavior across instances.

Amazon S3 provides durable, highly available, and globally accessible object storage that replaces the need for local file persistence. Migrating to S3 removes host-level dependencies and enables horizontal scalability.

---
### Step 1: Identify all file system dependencies
Search for the following patterns across the codebase:
- `new File(...)`
- `Paths.get(...)`
- `Files.write(...)`, `Files.readAllBytes(...)`
- `FileInputStream`, `FileOutputStream`
- Hard-coded string paths ("/var/...", "C:\\...")

---
### Step 2: Add AWS SDK dependency

**Maven (pom.xml):**
```xml
<!-- Add AWS SDK for Java v2 - S3 client -->
<dependency>
    <groupId>software.amazon.awssdk</groupId>
    <artifactId>s3</artifactId>
    <version>2.20.0</version>
</dependency>
```

**Gradle (build.gradle):**
```gradle
// Add AWS SDK for Java v2 - S3 client
implementation 'software.amazon.awssdk:s3:2.20.0'
```

---
### Step 3: Replace write operations with S3 uploads

**Before:**
```java
import java.nio.file.Files;
import java.nio.file.Paths;
import java.io.File;

public class ReportService {
    private static final String REPORT_PATH = "/var/data/reports/report.txt";
    
    public void saveReport(String content) throws IOException {
        File reportFile = new File(REPORT_PATH);
        Files.write(Paths.get(REPORT_PATH), content.getBytes());
    }
    
    public String loadReport() throws IOException {
        return new String(Files.readAllBytes(Paths.get(REPORT_PATH)));
    }
}
```

**After:**
```java
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

public class ReportService {
    private final S3Client s3Client;
    private final String bucketName;
    
    public ReportService() {
        this.s3Client = S3Client.builder().build();
        this.bucketName = System.getenv("S3_BUCKET_NAME"); // e.g., "my-app-reports"
    }
    
    public void saveReport(String content) {
        PutObjectRequest putRequest = PutObjectRequest.builder()
            .bucket(bucketName)
            .key("reports/report.txt")
            .contentType("text/plain")
            .build();
        
        s3Client.putObject(putRequest, RequestBody.fromString(content));
    }
    
    public String loadReport() {
        GetObjectRequest getRequest = GetObjectRequest.builder()
            .bucket(bucketName)
            .key("reports/report.txt")
            .build();
        
        return s3Client.getObject(getRequest, ResponseTransformer.toBytes()).asUtf8String();
    }
}
```

---
### Step 4: Configure IAM permissions

**IAM Policy for ECS Task Role / EC2 Instance Profile:**
```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": [
        "s3:PutObject",
        "s3:GetObject",
        "s3:DeleteObject",
        "s3:ListBucket"
      ],
      "Resource": [
        "arn:aws:s3:::my-app-reports",
        "arn:aws:s3:::my-app-reports/*"
      ]
    }
  ]
}
```

---
### Step 5: Update environment configuration

**application.properties:**
```properties
aws.s3.bucket.name=my-app-reports
aws.region=us-east-1
```

**ECS Task Definition (JSON fragment):**
```json
{
  "environment": [
    {
      "name": "S3_BUCKET_NAME",
      "value": "my-app-reports"
    },
    {
      "name": "AWS_REGION",
      "value": "us-east-1"
    }
  ],
  "taskRoleArn": "arn:aws:iam::123456789012:role/MyAppTaskRole"
}
```

---
### Step 6: Handle streaming for large files

For files >5MB, use streaming uploads:

```java
import software.amazon.awssdk.core.sync.RequestBody;
import java.nio.file.Path;

public void uploadLargeFile(Path tempFilePath) {
    PutObjectRequest putRequest = PutObjectRequest.builder()
        .bucket(bucketName)
        .key("uploads/" + tempFilePath.getFileName())
        .build();
    
    s3Client.putObject(putRequest, RequestBody.fromFile(tempFilePath));
}
```

---
### Common Pitfalls:

1. **Missing IAM permissions**: Ensure the ECS task role or EC2 instance profile has `s3:PutObject` and `s3:GetObject` permissions.
2. **Region mismatch**: S3 client must target the same region as your bucket or use global endpoint.
3. **Key naming**: Use forward slashes (/) for hierarchical organization, not backslashes.
4. **Error handling**: Wrap S3 calls in try-catch blocks to handle `S3Exception` (e.g., NoSuchKey, AccessDenied).
5. **Cost awareness**: S3 charges for storage and requests; implement lifecycle policies to delete old objects.
6. **Caching**: For frequently accessed files, consider caching in ElastiCache to reduce S3 GET costs.
```

### cr-java-0062 — Local File System Write Operations
- category: file-system-&-local-storage-dependencies
- severity: critical
- remediationName: Replace local file writes with Amazon S3 for durable storage
- remediationDesc: Migrate all local file write operations to Amazon S3 to ensure data durability, availability, and scalability in containerized and serverless environments.
- remediationDetail:

```
Local file system writes in cloud applications are fundamentally incompatible with ephemeral compute models. In ECS Fargate, EKS, Lambda, and auto-scaled EC2 instances, the local file system is destroyed when the container stops or the instance terminates. Data written to `/tmp`, `/var`, or application directories is permanently lost, causing critical failures:

- **Session data loss**: User uploads, temporary processing files vanish.
- **State corruption**: Partially written files leave inconsistent state.
- **Horizontal scaling failure**: New instances cannot access files written by other instances.

Amazon S3 provides 99.999999999% (11 nines) durability and unlimited scalability. By replacing local writes with S3 uploads, data persists independently of compute lifecycle, enabling stateless architectures required for cloud-native applications.

---
### Step 1: Identify local write patterns

Search for these patterns:
- `Files.write(...)`, `Files.copy(...)`
- `FileOutputStream`, `BufferedWriter`
- `PrintWriter`, `FileWriter`
- Temp file creation: `File.createTempFile(...)`
- Directory writes: `new File("/tmp/...").mkdirs()`

---
### Step 2: Add AWS SDK for S3

**Maven (pom.xml):**
```xml
<!-- AWS SDK for Java v2 - S3 -->
<dependency>
    <groupId>software.amazon.awssdk</groupId>
    <artifactId>s3</artifactId>
    <version>2.20.0</version>
</dependency>
```

**Gradle (build.gradle):**
```gradle
implementation 'software.amazon.awssdk:s3:2.20.0'
```

---
### Step 3: Replace basic file writes

**Before:**
```java
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

public class DataProcessor {
    public void saveProcessedData(String data) throws IOException {
        String filePath = "/tmp/processed/data.json";
        Files.write(Paths.get(filePath), data.getBytes());
    }
    
    public void exportReport(byte[] reportData) throws IOException {
        FileOutputStream fos = new FileOutputStream("/var/reports/monthly.pdf");
        fos.write(reportData);
        fos.close();
    }
}
```

**After:**
```java
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

public class DataProcessor {
    private final S3Client s3Client;
    private final String bucketName;
    
    public DataProcessor() {
        this.s3Client = S3Client.builder().build();
        this.bucketName = System.getenv("S3_BUCKET_NAME");
    }
    
    public void saveProcessedData(String data) {
        try {
            PutObjectRequest putRequest = PutObjectRequest.builder()
                .bucket(bucketName)
                .key("processed/data-" + System.currentTimeMillis() + ".json")
                .contentType("application/json")
                .build();
            
            s3Client.putObject(putRequest, RequestBody.fromString(data));
        } catch (S3Exception e) {
            throw new RuntimeException("Failed to save to S3", e);
        }
    }
    
    public void exportReport(byte[] reportData) {
        try {
            PutObjectRequest putRequest = PutObjectRequest.builder()
                .bucket(bucketName)
                .key("reports/monthly-" + System.currentTimeMillis() + ".pdf")
                .contentType("application/pdf")
                .build();
            
            s3Client.putObject(putRequest, RequestBody.fromBytes(reportData));
        } catch (S3Exception e) {
            throw new RuntimeException("Failed to upload report", e);
        }
    }
}
```

---
### Step 4: Handle streaming uploads for large files

For files >5MB, use multipart uploads:

**Before:**
```java
public void saveLargeFile(InputStream inputStream) throws IOException {
    FileOutputStream fos = new FileOutputStream("/tmp/large-file.bin");
    byte[] buffer = new byte[8192];
    int bytesRead;
    while ((bytesRead = inputStream.read(buffer)) != -1) {
        fos.write(buffer, 0, bytesRead);
    }
    fos.close();
}
```

**After:**
```java
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import java.io.InputStream;

public void saveLargeFile(InputStream inputStream, long contentLength) {
    PutObjectRequest putRequest = PutObjectRequest.builder()
        .bucket(bucketName)
        .key("uploads/large-file-" + System.currentTimeMillis() + ".bin")
        .contentLength(contentLength)
        .build();
    
    // SDK automatically handles multipart upload for streams >5MB
    s3Client.putObject(putRequest, RequestBody.fromInputStream(inputStream, contentLength));
}
```

---
### Step 5: Replace temp file operations

**Before:**
```java
import java.io.File;
import java.io.IOException;

public File processCsvUpload(byte[] csvData) throws IOException {
    File tempFile = File.createTempFile("upload-", ".csv");
    Files.write(tempFile.toPath(), csvData);
    // Process file...
    return tempFile;
}
```

**After:**
```java
import java.util.UUID;

public String processCsvUpload(byte[] csvData) {
    String key = "temp/" + UUID.randomUUID() + ".csv";
    
    PutObjectRequest putRequest = PutObjectRequest.builder()
        .bucket(bucketName)
        .key(key)
        .contentType("text/csv")
        .build();
    
    s3Client.putObject(putRequest, RequestBody.fromBytes(csvData));
    
    // Return S3 key instead of File
    return key;
}

// Cleanup after processing
public void cleanupTempFile(String s3Key) {
    DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
        .bucket(bucketName)
        .key(s3Key)
        .build();
    s3Client.deleteObject(deleteRequest);
}
```

---
### Step 6: Configure S3 bucket with lifecycle policies

**S3 Lifecycle Policy (delete temp files after 1 day):**
```json
{
  "Rules": [
    {
      "Id": "DeleteTempFiles",
      "Status": "Enabled",
      "Prefix": "temp/",
      "Expiration": {
        "Days": 1
      }
    },
    {
      "Id": "TransitionOldReports",
      "Status": "Enabled",
      "Prefix": "reports/",
      "Transitions": [
        {
          "Days": 30,
          "StorageClass": "GLACIER_IR"
        }
      ]
    }
  ]
}
```

Apply via AWS CLI:
```bash
aws s3api put-bucket-lifecycle-configuration \
  --bucket my-app-bucket \
  --lifecycle-configuration file://lifecycle.json
```

---
### Step 7: IAM permissions

**IAM Policy for ECS Task Role:**
```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": [
        "s3:PutObject",
        "s3:PutObjectAcl",
        "s3:DeleteObject"
      ],
      "Resource": "arn:aws:s3:::my-app-bucket/*"
    },
    {
      "Effect": "Allow",
      "Action": "s3:ListBucket",
      "Resource": "arn:aws:s3:::my-app-bucket"
    }
  ]
}
```

---
### Step 8: Environment configuration

**application.properties:**
```properties
aws.s3.bucket.name=my-app-bucket
aws.region=us-east-1
aws.s3.prefix.temp=temp/
aws.s3.prefix.processed=processed/
aws.s3.prefix.reports=reports/
```

**ECS Task Definition:**
```json
{
  "environment": [
    {"name": "S3_BUCKET_NAME", "value": "my-app-bucket"},
    {"name": "AWS_REGION", "value": "us-east-1"}
  ],
  "taskRoleArn": "arn:aws:iam::123456789012:role/MyAppTaskRole"
}
```

---
### Common Pitfalls:

1. **Missing cleanup**: Implement lifecycle policies or explicit deletion to avoid accumulating unused objects.
2. **Content-Type headers**: Always set correct MIME types for proper handling by browsers and downstream systems.
3. **Key naming**: Use hierarchical prefixes (e.g., `uploads/2026/04/`) for organization and S3 Select queries.
4. **Error handling**: Wrap all S3 operations in try-catch for `S3Exception` (network failures, permission issues).
5. **Concurrency**: S3 has no file locking; use DynamoDB or SQS for coordination if multiple instances write to same keys.
6. **Latency**: S3 write latency is ~50-100ms; for high-frequency writes, batch operations or use ElastiCache as write-through cache.
7. **Cost optimization**: Use S3 Intelligent-Tiering for unpredictable access patterns; Glacier for archival.
8. **Versioning**: Enable S3 versioning to prevent accidental overwrites and enable point-in-time recovery.
```

### cr-java-0063 — Java.io.File Usage for Data Storage
- category: file-system-&-local-storage-dependencies
- severity: critical
- remediationName: Migrate java.io.File operations to Amazon S3 using AWS SDK for Java v2
- remediationDesc: Replace all java.io.File-based persistent storage operations with Amazon S3 client calls to achieve cloud-native, durable, and scalable storage without host-level file system dependencies.
- remediationDetail:

```
**Root Cause:**
Applications using `java.io.File` for persistent data storage assume the local file system is durable, shared, and always available. In cloud-native environments—especially containers running on Amazon EKS, ECS, or Fargate—the local file system is ephemeral and isolated per instance. Data written to local disk is lost when the container terminates, cannot be shared across replicas, and does not scale horizontally. This violates the Twelve-Factor App principle of treating backing services as attached resources. Amazon S3 provides durable (99.999999999% durability), highly available, and infinitely scalable object storage that decouples storage from compute.

---
### Step 1: Add AWS SDK for Java v2 dependency
Add the S3 client library to your project:

**Maven (pom.xml):**
```xml
<dependency>
    <groupId>software.amazon.awssdk</groupId>
    <artifactId>s3</artifactId>
    <version>2.20.26</version>
</dependency>
```

**Gradle (build.gradle):**
```gradle
implementation 'software.amazon.awssdk:s3:2.20.26'
```

---
### Step 2: Replace file write operations with S3 PutObject

**Before:**
```java
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

public class DataPersistence {
    public void saveReport(String reportId, byte[] data) throws IOException {
        File outputFile = new File("/var/app/reports/" + reportId + ".pdf");
        outputFile.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(outputFile)) {
            fos.write(data);
        }
    }
}
```

**After:**
```java
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

public class DataPersistence {
    private final S3Client s3Client;
    private final String bucketName;

    public DataPersistence() {
        // AWS SDK v2 auto-discovers credentials from EC2 instance profile, ECS task role, or environment variables
        this.s3Client = S3Client.builder().build();
        this.bucketName = System.getenv("S3_REPORTS_BUCKET");
    }

    public void saveReport(String reportId, byte[] data) {
        PutObjectRequest putRequest = PutObjectRequest.builder()
            .bucket(bucketName)
            .key("reports/" + reportId + ".pdf")
            .contentType("application/pdf")
            .build();
        
        s3Client.putObject(putRequest, RequestBody.fromBytes(data));
    }
}
```

---
### Step 3: Replace file read operations with S3 GetObject

**Before:**
```java
import java.io.File;
import java.nio.file.Files;

public byte[] loadReport(String reportId) throws IOException {
    File reportFile = new File("/var/app/reports/" + reportId + ".pdf");
    return Files.readAllBytes(reportFile.toPath());
}
```

**After:**
```java
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

public byte[] loadReport(String reportId) {
    GetObjectRequest getRequest = GetObjectRequest.builder()
        .bucket(bucketName)
        .key("reports/" + reportId + ".pdf")
        .build();
    
    ResponseBytes<GetObjectResponse> objectBytes = s3Client.getObjectAsBytes(getRequest);
    return objectBytes.asByteArray();
}
```

---
### Step 4: Replace file existence checks

**Before:**
```java
public boolean reportExists(String reportId) {
    File reportFile = new File("/var/app/reports/" + reportId + ".pdf");
    return reportFile.exists();
}
```

**After:**
```java
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

public boolean reportExists(String reportId) {
    try {
        HeadObjectRequest headRequest = HeadObjectRequest.builder()
            .bucket(bucketName)
            .key("reports/" + reportId + ".pdf")
            .build();
        s3Client.headObject(headRequest);
        return true;
    } catch (NoSuchKeyException e) {
        return false;
    }
}
```

---
### Step 5: Replace file deletion

**Before:**
```java
public void deleteReport(String reportId) {
    File reportFile = new File("/var/app/reports/" + reportId + ".pdf");
    reportFile.delete();
}
```

**After:**
```java
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;

public void deleteReport(String reportId) {
    DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
        .bucket(bucketName)
        .key("reports/" + reportId + ".pdf")
        .build();
    s3Client.deleteObject(deleteRequest);
}
```

---
### Step 6: Infrastructure configuration

**Terraform S3 bucket creation:**
```hcl
resource "aws_s3_bucket" "reports" {
  bucket = "myapp-reports-${var.environment}"
}

resource "aws_s3_bucket_versioning" "reports" {
  bucket = aws_s3_bucket.reports.id
  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "reports" {
  bucket = aws_s3_bucket.reports.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}
```

**IAM policy for ECS task role:**
```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": [
        "s3:PutObject",
        "s3:GetObject",
        "s3:DeleteObject",
        "s3:HeadObject"
      ],
      "Resource": "arn:aws:s3:::myapp-reports-prod/reports/*"
    }
  ]
}
```

**Environment variable configuration:**
```yaml
# ECS task definition snippet
containerDefinitions:
  - name: app
    environment:
      - name: S3_REPORTS_BUCKET
        value: myapp-reports-prod
      - name: AWS_REGION
        value: us-east-1
```

---
### Step 7: Handle large files with multipart uploads

For files >100MB, use S3TransferManager:

```java
import software.amazon.awssdk.transfer.s3.S3TransferManager;
import software.amazon.awssdk.transfer.s3.model.FileUpload;
import software.amazon.awssdk.transfer.s3.model.UploadFileRequest;
import java.nio.file.Paths;

public void uploadLargeFile(String key, String localFilePath) {
    S3TransferManager transferManager = S3TransferManager.create();
    
    UploadFileRequest uploadRequest = UploadFileRequest.builder()
        .putObjectRequest(req -> req.bucket(bucketName).key(key))
        .source(Paths.get(localFilePath))
        .build();
    
    FileUpload upload = transferManager.uploadFile(uploadRequest);
    upload.completionFuture().join();
}
```

---
### Common Pitfalls:
1. **Hardcoded bucket names**: Use environment variables or AWS Systems Manager Parameter Store
2. **Missing IAM permissions**: Ensure ECS task role or EC2 instance profile has s3:PutObject, s3:GetObject permissions
3. **No error handling**: Wrap S3 calls in try-catch for `S3Exception`, implement retry logic
4. **Ignoring object metadata**: Set ContentType to enable proper browser rendering (e.g., `application/pdf`, `image/jpeg`)
5. **Not closing S3Client**: Use try-with-resources or properly close clients to avoid connection leaks
6. **Performance**: For high-throughput workloads, consider S3 Transfer Acceleration or use async client (`S3AsyncClient`)
7. **Cost**: Enable S3 Intelligent-Tiering for automatic cost optimization on infrequently accessed data
8. **Security**: Enable bucket encryption, block public access, use VPC endpoints to avoid data transfer charges
```

### cr-java-0085 — EJB 2.x Usage
- category: legacy-framework-issues
- severity: high
- remediationName: Migrate EJB 2.x to Spring Boot with AWS managed services
- remediationDesc: Replace EJB 2.x components with Spring Boot microservices using Spring Data JPA, Spring MVC REST APIs, and AWS managed services (RDS, SQS, SNS) for persistence, messaging, and transactions.
- remediationDetail:

```
Enterprise JavaBeans 2.x (EJB 2.x) was designed for heavyweight application servers (WebLogic, WebSphere, JBoss) with complex deployment descriptors (ejb-jar.xml, weblogic-ejb-jar.xml), JNDI lookups, and container-managed resources. These architectural patterns are fundamentally incompatible with cloud-native principles:

1. **Heavy container dependencies**: EJB 2.x requires full Java EE application servers (hundreds of MBs), making containers bloated and slow to start
2. **Complex deployment**: XML descriptors, home/remote interfaces, and vendor-specific extensions create brittle deployments
3. **Poor horizontal scaling**: Stateful session beans and entity beans with instance-level locking prevent effective horizontal scaling
4. **Vendor lock-in**: WebLogic/WebSphere-specific features (clustering, JMS) don't translate to AWS
5. **Resource inefficiency**: Container overhead consumes memory/CPU that could be used for application logic

Spring Boot eliminates these issues with embedded web servers, annotation-based configuration, and cloud-native integrations. AWS managed services replace EJB container features:

- **Entity Beans** → Spring Data JPA + Amazon RDS
- **Session Beans** → Spring @Service components
- **Message-Driven Beans** → Spring @SqsListener + Amazon SQS
- **Container-Managed Transactions** → Spring @Transactional

---
### Step 1: Inventory EJB 2.x components

Identify:
- **Entity Beans** (CMP/BMP): `javax.ejb.EntityBean` implementations
- **Session Beans**: `javax.ejb.SessionBean` (Stateless/Stateful)
- **Message-Driven Beans**: `javax.ejb.MessageDrivenBean`
- Deployment descriptors: `ejb-jar.xml`, `weblogic-ejb-jar.xml`
- JNDI lookups: `InitialContext.lookup("java:comp/env/ejb/...")`

---
### Step 2: Migrate Entity Beans to Spring Data JPA

**Before (EJB 2.x Entity Bean with CMP):**
```java
// CustomerBean.java
import javax.ejb.EntityBean;
import javax.ejb.EntityContext;

public abstract class CustomerBean implements EntityBean {
    private EntityContext context;
    
    // Abstract CMP getters/setters
    public abstract String getCustomerId();
    public abstract void setCustomerId(String id);
    public abstract String getName();
    public abstract void setName(String name);
    public abstract String getEmail();
    public abstract void setEmail(String email);
    
    // Lifecycle methods
    public String ejbCreate(String customerId, String name, String email) {
        setCustomerId(customerId);
        setName(name);
        setEmail(email);
        return null;
    }
    
    public void ejbPostCreate(String customerId, String name, String email) {}
    public void ejbActivate() {}
    public void ejbPassivate() {}
    public void ejbLoad() {}
    public void ejbStore() {}
    public void ejbRemove() {}
    public void setEntityContext(EntityContext ctx) { this.context = ctx; }
    public void unsetEntityContext() { this.context = null; }
}

// CustomerHome.java
import javax.ejb.CreateException;
import javax.ejb.EJBHome;
import javax.ejb.FinderException;
import java.rmi.RemoteException;

public interface CustomerHome extends EJBHome {
    Customer create(String customerId, String name, String email) 
        throws CreateException, RemoteException;
    Customer findByPrimaryKey(String customerId) 
        throws FinderException, RemoteException;
}

// Customer.java (Remote interface)
import javax.ejb.EJBObject;
import java.rmi.RemoteException;

public interface Customer extends EJBObject {
    String getName() throws RemoteException;
    void setName(String name) throws RemoteException;
    String getEmail() throws RemoteException;
    void setEmail(String email) throws RemoteException;
}
```

**ejb-jar.xml:**
```xml
<ejb-jar>
  <enterprise-beans>
    <entity>
      <ejb-name>CustomerEJB</ejb-name>
      <home>com.example.CustomerHome</home>
      <remote>com.example.Customer</remote>
      <ejb-class>com.example.CustomerBean</ejb-class>
      <persistence-type>Container</persistence-type>
      <prim-key-class>java.lang.String</prim-key-class>
      <cmp-field><field-name>customerId</field-name></cmp-field>
      <cmp-field><field-name>name</field-name></cmp-field>
      <cmp-field><field-name>email</field-name></cmp-field>
      <primkey-field>customerId</primkey-field>
    </entity>
  </enterprise-beans>
</ejb-jar>
```

**After (Spring Data JPA with RDS):**
```java
// Add to pom.xml:
// <parent>
//   <groupId>org.springframework.boot</groupId>
//   <artifactId>spring-boot-starter-parent</artifactId>
//   <version>3.2.0</version>
// </parent>
// <dependency>
//   <groupId>org.springframework.boot</groupId>
//   <artifactId>spring-boot-starter-data-jpa</artifactId>
// </dependency>
// <dependency>
//   <groupId>org.postgresql</groupId>
//   <artifactId>postgresql</artifactId>
// </dependency>
// <dependency>
//   <groupId>com.amazonaws.secretsmanager</groupId>
//   <artifactId>aws-secretsmanager-jdbc</artifactId>
//   <version>1.0.8</version>
// </dependency>

import jakarta.persistence.*;
import lombok.Data;

@Entity
@Table(name = "customers")
@Data
public class Customer {
    @Id
    @Column(name = "customer_id")
    private String customerId;
    
    @Column(nullable = false)
    private String name;
    
    @Column(nullable = false, unique = true)
    private String email;
    
    @Column(name = "created_at")
    private LocalDateTime createdAt;
    
    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CustomerRepository extends JpaRepository<Customer, String> {
    Optional<Customer> findByEmail(String email);
}

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerService {
    private final CustomerRepository repository;
    
    public CustomerService(CustomerRepository repository) {
        this.repository = repository;
    }
    
    @Transactional
    public Customer createCustomer(String customerId, String name, String email) {
        Customer customer = new Customer();
        customer.setCustomerId(customerId);
        customer.setName(name);
        customer.setEmail(email);
        return repository.save(customer);
    }
    
    public Customer getCustomer(String customerId) {
        return repository.findById(customerId)
            .orElseThrow(() -> new CustomerNotFoundException(customerId));
    }
    
    @Transactional
    public Customer updateCustomer(String customerId, String name, String email) {
        Customer customer = getCustomer(customerId);
        customer.setName(name);
        customer.setEmail(email);
        return repository.save(customer);
    }
}

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/customers")
public class CustomerController {
    private final CustomerService customerService;
    
    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }
    
    @PostMapping
    public Customer createCustomer(@RequestBody CustomerRequest request) {
        return customerService.createCustomer(
            request.getCustomerId(),
            request.getName(),
            request.getEmail()
        );
    }
    
    @GetMapping("/{id}")
    public Customer getCustomer(@PathVariable String id) {
        return customerService.getCustomer(id);
    }
}
```

**application.yml with RDS and Secrets Manager:**
```yaml
spring:
  datasource:
    url: jdbc-secretsmanager:postgresql://mydb.abc123.us-east-1.rds.amazonaws.com:5432/customers
    username: myapp-db-secret
    driver-class-name: com.amazonaws.secretsmanager.sql.AWSSecretsManagerPostgreSQLDriver
  jpa:
    hibernate:
      ddl-auto: validate
    properties:
      hibernate:
        dialect: org.hibernate.dialect.PostgreSQLDialect
    show-sql: false
```

**Create RDS database:**
```bash
aws rds create-db-instance \
  --db-instance-identifier myapp-db \
  --db-instance-class db.t3.medium \
  --engine postgres \
  --engine-version 15.4 \
  --master-username admin \
  --master-user-password "temp-password" \
  --allocated-storage 100 \
  --storage-encrypted \
  --vpc-security-group-ids sg-abc123 \
  --db-subnet-group-name my-subnet-group

# Store credentials in Secrets Manager
aws secretsmanager create-secret \
  --name myapp-db-secret \
  --secret-string '{"username":"admin","password":"SecurePass123!","host":"mydb.abc123.us-east-1.rds.amazonaws.com","port":5432,"dbname":"customers"}'
```

---
### Step 3: Migrate Session Beans to Spring Services

**Before (EJB 2.x Stateless Session Bean):**
```java
// OrderProcessorBean.java
import javax.ejb.SessionBean;
import javax.ejb.SessionContext;
import javax.naming.InitialContext;

public class OrderProcessorBean implements SessionBean {
    private SessionContext context;
    
    public void processOrder(String orderId) throws Exception {
        InitialContext ctx = new InitialContext();
        CustomerHome customerHome = (CustomerHome) ctx.lookup("java:comp/env/ejb/Customer");
        Customer customer = customerHome.findByPrimaryKey(orderId);
        
        // Business logic
        String email = customer.getEmail();
        sendConfirmation(email);
    }
    
    private void sendConfirmation(String email) {
        // Email logic
    }
    
    public void ejbCreate() {}
    public void ejbRemove() {}
    public void ejbActivate() {}
    public void ejbPassivate() {}
    public void setSessionContext(SessionContext ctx) { this.context = ctx; }
}
```

**After (Spring Service):**
```java
// Add to pom.xml:
// <dependency>
//   <groupId>software.amazon.awssdk</groupId>
//   <artifactId>ses</artifactId>
//   <version>2.20.26</version>
// </dependency>

import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.*;

@Service
public class OrderProcessor {
    private final CustomerService customerService;
    private final SesClient sesClient;
    
    public OrderProcessor(CustomerService customerService) {
        this.customerService = customerService;
        this.sesClient = SesClient.builder().build();
    }
    
    @Transactional
    public void processOrder(String orderId) {
        Customer customer = customerService.getCustomer(orderId);
        sendConfirmation(customer.getEmail());
    }
    
    private void sendConfirmation(String email) {
        SendEmailRequest request = SendEmailRequest.builder()
            .source("noreply@example.com")
            .destination(Destination.builder().toAddresses(email).build())
            .message(Message.builder()
                .subject(Content.builder().data("Order Confirmation").build())
                .body(Body.builder()
                    .text(Content.builder().data("Your order has been confirmed.").build())
                    .build())
                .build())
            .build();
        
        sesClient.sendEmail(request);
    }
}
```

---
### Step 4: Migrate Message-Driven Beans to SQS Listeners

**Before (EJB 2.x MDB):**
```java
import javax.ejb.MessageDrivenBean;
import javax.ejb.MessageDrivenContext;
import javax.jms.Message;
import javax.jms.MessageListener;
import javax.jms.TextMessage;

public class OrderMDB implements MessageDrivenBean, MessageListener {
    private MessageDrivenContext context;
    
    public void onMessage(Message message) {
        try {
            TextMessage textMsg = (TextMessage) message;
            String orderId = textMsg.getText();
            processOrder(orderId);
        } catch (Exception e) {
            context.setRollbackOnly();
        }
    }
    
    private void processOrder(String orderId) {
        // Business logic
    }
    
    public void ejbCreate() {}
    public void ejbRemove() {}
    public void setMessageDrivenContext(MessageDrivenContext ctx) { this.context = ctx; }
}
```

**After (Spring SQS Listener):**
```java
// Add to pom.xml:
// <dependency>
//   <groupId>io.awspring.cloud</groupId>
//   <artifactId>spring-cloud-aws-starter-sqs</artifactId>
//   <version>3.1.0</version>
// </dependency>

import io.awspring.cloud.sqs.annotation.SqsListener;
import org.springframework.stereotype.Component;

@Component
public class OrderMessageListener {
    private final OrderProcessor orderProcessor;
    
    public OrderMessageListener(OrderProcessor orderProcessor) {
        this.orderProcessor = orderProcessor;
    }
    
    @SqsListener("${aws.sqs.order-queue}")
    public void receiveMessage(String orderId) {
        orderProcessor.processOrder(orderId);
    }
}
```

**application.yml:**
```yaml
aws:
  sqs:
    order-queue: https://sqs.us-east-1.amazonaws.com/123456789012/order-queue
```

**Create SQS queue:**
```bash
aws sqs create-queue \
  --queue-name order-queue \
  --attributes VisibilityTimeout=300,MessageRetentionPeriod=1209600
```

---
### Step 5: Configure ECS deployment

**Dockerfile:**
```dockerfile
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY target/myapp-1.0.0.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

**ECS Task Definition:**
```json
{
  "family": "myapp",
  "taskRoleArn": "arn:aws:iam::123456789012:role/EcsTaskRole",
  "executionRoleArn": "arn:aws:iam::123456789012:role/EcsExecutionRole",
  "networkMode": "awsvpc",
  "requiresCompatibilities": ["FARGATE"],
  "cpu": "1024",
  "memory": "2048",
  "containerDefinitions": [
    {
      "name": "app",
      "image": "123456789012.dkr.ecr.us-east-1.amazonaws.com/myapp:latest",
      "portMappings": [
        {"containerPort": 8080, "protocol": "tcp"}
      ],
      "environment": [
        {"name": "SPRING_PROFILES_ACTIVE", "value": "prod"}
      ],
      "logConfiguration": {
        "logDriver": "awslogs",
        "options": {
          "awslogs-group": "/ecs/myapp",
          "awslogs-region": "us-east-1",
          "awslogs-stream-prefix": "app"
        }
      }
    }
  ]
}
```

**IAM Task Role:**
```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": [
        "secretsmanager:GetSecretValue",
        "sqs:ReceiveMessage",
        "sqs:DeleteMessage",
        "sqs:GetQueueAttributes",
        "ses:SendEmail",
        "ses:SendRawEmail"
      ],
      "Resource": [
        "arn:aws:secretsmanager:us-east-1:123456789012:secret:myapp-db-secret*",
        "arn:aws:sqs:us-east-1:123456789012:order-queue",
        "arn:aws:ses:us-east-1:123456789012:identity/*"
      ]
    }
  ]
}
```

---
### Common Pitfalls

1. **Not externalizing configuration**: EJB 2.x often hard-codes JNDI names and connection strings. Use Spring externalized config with AWS Parameter Store or Secrets Manager.

2. **Missing transaction boundaries**: EJB container-managed transactions (CMT) automatically wrap methods. In Spring, explicitly use `@Transactional`.

3. **Stateful session bean migration**: Don't migrate stateful beans to stateless Spring services. Use client-side state (JWT tokens) or Amazon ElastiCache for session storage.

4. **Ignoring distributed transactions**: EJB 2.x supports XA transactions across multiple resources. Spring Boot does not. Refactor to saga patterns or use AWS Step Functions for orchestration.

5. **Not optimizing RDS connections**: Spring Boot with HikariCP is more efficient than EJB connection pools, but you must tune pool sizes for Fargate's limited memory.

6. **Security migration**: EJB 2.x uses container-managed security (JAAS). Migrate to Spring Security with Amazon Cognito for authentication.
```

### cr-java-0098 — Resource Leaks
- category: resource-management
- severity: critical
- remediationName: Implement try-with-resources for automatic resource management
- remediationDesc: Replace manual resource cleanup with Java's try-with-resources pattern to ensure all AutoCloseable resources (connections, streams, sockets) are automatically closed, preventing resource exhaustion in containerized AWS environments.
- remediationDetail:

```
Resource leaks occur when database connections, file handles, network sockets, or streams are opened but never properly closed. In traditional on-premises deployments with abundant resources, these leaks might go unnoticed for extended periods. However, in cloud container environments (Amazon ECS, EKS, or Lambda), resource limits are strictly enforced. Containers have constrained memory, file descriptors, and connection pools. Unclosed resources accumulate over time, eventually exhausting available system resources and causing OutOfMemoryErrors, "Too many open files" errors, or connection pool starvation. This results in application crashes, degraded performance, and cascading failures across microservices.

The try-with-resources statement, introduced in Java 7 and enhanced in Java 9, provides automatic resource management for any object implementing the AutoCloseable interface. Resources declared in the try clause are automatically closed when the block exits, regardless of whether execution completes normally or via exception. This pattern eliminates the need for explicit finally blocks and ensures deterministic cleanup.

---
### Step 1: Identify resource leak patterns

Scan the codebase for these anti-patterns:
- Database connections opened without try-with-resources
- File streams (FileInputStream, FileOutputStream, BufferedReader) not in try-with-resources
- Network sockets (Socket, ServerSocket) manually managed
- HTTP clients (HttpURLConnection, CloseableHttpClient) not closed
- AWS SDK clients not properly closed
- ResultSet, Statement, PreparedStatement not closed

Search for patterns:
```bash
grep -r "new FileInputStream" .
grep -r "DriverManager.getConnection" .
grep -r "\.close()" . | grep "finally"
```

---
### Step 2: Refactor database connection handling

**Before:**
```java
// Legacy pattern with manual cleanup - resource leak risk
Connection conn = null;
PreparedStatement stmt = null;
ResultSet rs = null;

try {
    conn = DriverManager.getConnection(jdbcUrl, user, password);
    stmt = conn.prepareStatement("SELECT * FROM users WHERE id = ?");
    stmt.setInt(1, userId);
    rs = stmt.executeQuery();
    
    while (rs.next()) {
        // Process results
    }
} catch (SQLException e) {
    logger.error("Database error", e);
} finally {
    // Error-prone manual cleanup - often missed or incomplete
    if (rs != null) try { rs.close(); } catch (SQLException e) {}
    if (stmt != null) try { stmt.close(); } catch (SQLException e) {}
    if (conn != null) try { conn.close(); } catch (SQLException e) {}
}
```

**After:**
```java
// AWS RDS connection with automatic resource management
// Maven: software.amazon.jdbc:aws-advanced-jdbc-wrapper:2.3.1

try (Connection conn = DriverManager.getConnection(
         "jdbc:aws-wrapper:postgresql://" + System.getenv("RDS_ENDPOINT") + ":5432/mydb",
         System.getenv("DB_USERNAME"),
         System.getenv("DB_PASSWORD"));
     PreparedStatement stmt = conn.prepareStatement("SELECT * FROM users WHERE id = ?");
) {
    stmt.setInt(1, userId);
    
    try (ResultSet rs = stmt.executeQuery()) {
        while (rs.next()) {
            // Process results
        }
    }
    // All resources automatically closed in reverse order
} catch (SQLException e) {
    logger.error("Database error", e);
    throw new DataAccessException("Failed to query user", e);
}
```

---
### Step 3: Refactor file I/O operations

**Before:**
```java
// Resource leak - FileInputStream never closed on exception
FileInputStream fis = new FileInputStream("/tmp/data.txt");
BufferedReader reader = new BufferedReader(new InputStreamReader(fis));
String line = reader.readLine();
// Missing close() - resources leaked
```

**After:**
```java
// Use AWS S3 instead of local file system in containers
// Maven: software.amazon.awssdk:s3:2.20.0

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.core.ResponseInputStream;

try (S3Client s3Client = S3Client.builder()
         .region(Region.of(System.getenv("AWS_REGION")))
         .build()) {
    
    GetObjectRequest getRequest = GetObjectRequest.builder()
        .bucket(System.getenv("S3_BUCKET_NAME"))
        .key("data/data.txt")
        .build();
    
    try (ResponseInputStream<?> s3InputStream = s3Client.getObject(getRequest);
         BufferedReader reader = new BufferedReader(new InputStreamReader(s3InputStream))) {
        
        String line;
        while ((line = reader.readLine()) != null) {
            // Process line
        }
    }
    // All resources automatically closed
}
```

---
### Step 4: Refactor AWS SDK client lifecycle

**Before:**
```java
// Clients created per-request - connection pool exhaustion
public void sendMessage(String message) {
    SqsClient sqsClient = SqsClient.create();
    sqsClient.sendMessage(req -> req.queueUrl(queueUrl).messageBody(message));
    // Client never closed - leaks HTTP connections
}
```

**After:**
```java
// Singleton client with proper lifecycle management
// Maven: software.amazon.awssdk:sqs:2.20.0

import software.amazon.awssdk.services.sqs.SqsClient;
import javax.annotation.PreDestroy;

@Component
public class MessageService {
    private final SqsClient sqsClient;
    
    public MessageService() {
        // Create once, reuse across requests
        this.sqsClient = SqsClient.builder()
            .region(Region.of(System.getenv("AWS_REGION")))
            .build();
    }
    
    public void sendMessage(String message) {
        String queueUrl = System.getenv("SQS_QUEUE_URL");
        sqsClient.sendMessage(req -> req
            .queueUrl(queueUrl)
            .messageBody(message));
    }
    
    @PreDestroy
    public void cleanup() {
        // Properly close on application shutdown
        if (sqsClient != null) {
            sqsClient.close();
        }
    }
}
```

---
### Step 5: Connection pool configuration for RDS

**application.properties:**
```properties
# HikariCP connection pool configuration
spring.datasource.hikari.maximum-pool-size=20
spring.datasource.hikari.minimum-idle=5
spring.datasource.hikari.connection-timeout=30000
spring.datasource.hikari.idle-timeout=600000
spring.datasource.hikari.max-lifetime=1800000
spring.datasource.hikari.leak-detection-threshold=60000

# RDS connection
spring.datasource.url=jdbc:aws-wrapper:postgresql://${RDS_ENDPOINT}:5432/${DB_NAME}
spring.datasource.username=${DB_USERNAME}
spring.datasource.password=${DB_PASSWORD}
```

---
### Step 6: Configure CloudWatch monitoring

**CloudWatch Logs Insights query for resource leaks:**
```sql
fields @timestamp, @message
| filter @message like /OutOfMemoryError|Too many open files|Connection pool exhausted/
| sort @timestamp desc
| limit 100
```

**ECS Task Definition with resource limits:**
```json
{
  "family": "my-service",
  "containerDefinitions": [{
    "name": "app",
    "image": "my-app:latest",
    "memory": 1024,
    "memoryReservation": 512,
    "ulimits": [{
      "name": "nofile",
      "softLimit": 1024,
      "hardLimit": 4096
    }],
    "logConfiguration": {
      "logDriver": "awslogs",
      "options": {
        "awslogs-group": "/ecs/my-service",
        "awslogs-region": "us-east-1",
        "awslogs-stream-prefix": "ecs"
      }
    }
  }]
}
```

---
### Common Pitfalls:

1. **Nested try-with-resources ordering**: Resources are closed in reverse order of declaration. Ensure dependent resources (like ResultSet depending on Statement) are declared in correct order.

2. **Multiple resource variables**: Separate multiple resources with semicolons, not commas:
   ```java
   try (Resource1 r1 = ...; Resource2 r2 = ...) { }
   ```

3. **AWS SDK client reuse**: Don't create SDK clients per-request. Create once as singleton/bean and reuse. Only close on application shutdown.

4. **Connection pool configuration**: Set appropriate pool sizes based on RDS instance limits and application concurrency needs.

5. **Exception suppression**: Exceptions thrown during close() are suppressed. Use `Throwable.getSuppressed()` if you need to inspect them.

6. **Null checks**: try-with-resources handles null resources gracefully (no NPE on close), but initialization exceptions still propagate.

7. **Lambda cold starts**: In AWS Lambda, reuse SDK clients across invocations by declaring them outside the handler method as static fields.
```

### cr-java-0107 — WAR Packaging
- category: build-&-deployment
- severity: low
- remediationName: Convert WAR to executable JAR with embedded Tomcat for AWS containerization
- remediationDesc: Migrate from WAR packaging to executable JAR with embedded servlet container (Spring Boot or embedded Tomcat) to enable container deployment on Amazon ECS, EKS, or AWS Fargate without external application servers.
- remediationDetail:

```
WAR files assume deployment to an external application server (Tomcat, JBoss, WebLogic) which introduces operational complexity in cloud environments. These servers require separate installation, configuration, licensing, and maintenance. In containerized AWS environments (ECS, EKS, Fargate), embedding the servlet container within an executable JAR simplifies deployment, reduces attack surface, and enables true immutable infrastructure.

The root cause is the traditional Java EE deployment model where application logic is separated from the runtime container. This creates a two-layer deployment problem: first deploy the server, then deploy the application. Cloud-native applications bundle everything into a single executable artifact that contains the application code, dependencies, and HTTP server.

---
### Step 1: Identify current WAR packaging configuration
Search for:
- `<packaging>war</packaging>` in `pom.xml`
- `apply plugin: 'war'` in `build.gradle`
- `WEB-INF/web.xml` deployment descriptors
- External server configurations (server.xml, context.xml)

---
### Step 2: Add Spring Boot with embedded Tomcat

**Before (pom.xml):**
```xml
<project>
  <packaging>war</packaging>
  <dependencies>
    <dependency>
      <groupId>javax.servlet</groupId>
      <artifactId>javax.servlet-api</artifactId>
      <version>4.0.1</version>
      <scope>provided</scope>
    </dependency>
  </dependencies>
</project>
```

**After (pom.xml):**
```xml
<project>
  <packaging>jar</packaging>
  <parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.2.0</version>
  </parent>
  <dependencies>
    <!-- Embedded Tomcat included by default -->
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
    <!-- Convert existing servlets to Spring MVC controllers -->
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-starter-tomcat</artifactId>
    </dependency>
  </dependencies>
  <build>
    <plugins>
      <plugin>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-maven-plugin</artifactId>
      </plugin>
    </plugins>
  </build>
</project>
```

---
### Step 3: Create main application class

**Before:** No main class, WAR deployed to external Tomcat

**After:**
```java
// src/main/java/com/example/Application.java
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.web.servlet.ServletComponentScan;

@SpringBootApplication
@ServletComponentScan // Enables @WebServlet, @WebFilter annotations
public class Application {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
```

---
### Step 4: Migrate servlets to Spring MVC controllers

**Before:**
```java
@WebServlet("/api/users")
public class UserServlet extends HttpServlet {
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) {
        resp.setContentType("application/json");
        resp.getWriter().write("{\"users\":[...]}");
    }
}
```

**After:**
```java
@RestController
@RequestMapping("/api")
public class UserController {
    @GetMapping("/users")
    public ResponseEntity<List<User>> getUsers() {
        return ResponseEntity.ok(userService.findAll());
    }
}
```

---
### Step 5: Configure embedded Tomcat

**application.yml:**
```yaml
server:
  port: 8080
  tomcat:
    threads:
      max: 200
      min-spare: 10
    connection-timeout: 20s
    max-connections: 8192
  compression:
    enabled: true
    mime-types: application/json,text/html,text/xml
```

---
### Step 6: Create Dockerfile for AWS ECS/EKS

```dockerfile
FROM amazoncorretto:17-alpine
WORKDIR /app
COPY target/application.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
```

---
### Step 7: Build and test

```bash
mvn clean package
java -jar target/application.jar
# Test: curl http://localhost:8080/api/users
```

---
### Step 8: Deploy to Amazon ECS Fargate

**ECS Task Definition (task-def.json):**
```json
{
  "family": "java-app",
  "networkMode": "awsvpc",
  "requiresCompatibilities": ["FARGATE"],
  "cpu": "512",
  "memory": "1024",
  "containerDefinitions": [
    {
      "name": "app",
      "image": "123456789012.dkr.ecr.us-east-1.amazonaws.com/java-app:latest",
      "portMappings": [
        {
          "containerPort": 8080,
          "protocol": "tcp"
        }
      ],
      "logConfiguration": {
        "logDriver": "awslogs",
        "options": {
          "awslogs-group": "/ecs/java-app",
          "awslogs-region": "us-east-1",
          "awslogs-stream-prefix": "ecs"
        }
      }
    }
  ]
}
```

---
### Common Pitfalls:
1. **JSP Dependencies**: If using JSPs, add `spring-boot-starter-tomcat` and `tomcat-embed-jasper` explicitly
2. **Servlet Filters**: Ensure filters are registered via `@WebFilter` or `FilterRegistrationBean`
3. **Context Path**: Configure `server.servlet.context-path` if application expects non-root context
4. **Static Resources**: Move from `src/main/webapp` to `src/main/resources/static` or `src/main/resources/public`
5. **Security Manager**: Remove Java Security Manager configurations (deprecated in Java 17+)
6. **JNDI Resources**: Replace with Spring-managed DataSource beans or AWS Secrets Manager integration
```

### cr-java-0111 — Clock/Time Dependencies
- category: configuration-management
- severity: high
- remediationName: Replace java.util.Date/Timer with java.time API and standardize on UTC across all services
- remediationDesc: Eliminate timezone and clock synchronization issues by migrating all time-sensitive code from java.util.Date, java.util.Calendar, and java.util.Timer to the java.time API (Instant, ZonedDateTime, Clock). Standardize on UTC for all database storage, logging, and inter-service communication.
- remediationDetail:

```
Legacy Java time APIs (`java.util.Date`, `java.util.Calendar`, `SimpleDateFormat`) are timezone-dependent, mutable, and non-thread-safe, causing subtle bugs in distributed cloud environments. When applications run across multiple AWS regions, availability zones, or container instances, inconsistent timezone settings lead to:
1. **Scheduling failures**: Cron jobs or timers using local system time may execute at different wall-clock times across instances.
2. **Data corruption**: Timestamps stored with implicit local timezone (e.g., EST) become ambiguous when read by a service in a different region (e.g., UTC in eu-west-1).
3. **Clock skew issues**: `System.currentTimeMillis()` relies on the host OS clock, which can drift in virtual machines, especially after VM snapshots or migration.
4. **DST bugs**: Daylight saving time transitions cause logic errors when scheduling or calculating durations.

The `java.time` API (JSR-310, introduced in Java 8) provides immutable, thread-safe classes with explicit timezone handling:
- `Instant`: Represents a point on the UTC timeline (no timezone).
- `ZonedDateTime`: Explicit timezone-aware timestamp.
- `Clock`: Abstraction for time sources, enabling testability and synchronization with external time services (NTP, AWS Time Sync Service).

In AWS, all services (CloudWatch, RDS, DynamoDB) use UTC internally. Applications should store and transmit timestamps in UTC (ISO 8601 format) and convert to local timezones only at the presentation layer.

---
### Step 1: Audit time-related code patterns
Search for:
- `new Date()`, `new Date(long)`
- `Calendar.getInstance()`
- `SimpleDateFormat`, `DateFormat`
- `System.currentTimeMillis()`
- `java.util.Timer`, `TimerTask`
- Implicit timezone usage: any date/time operation without explicit timezone or using `TimeZone.getDefault()`

**Anti-patterns:**
```java
Date now = new Date(); // Uses system default timezone
Calendar cal = Calendar.getInstance(); // Timezone-dependent
SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss"); // Not thread-safe, uses default timezone
String formatted = sdf.format(now); // Ambiguous timezone
```

---
### Step 2: Replace java.util.Date/Calendar with java.time.Instant and ZonedDateTime

**Before (legacy Date with implicit timezone):**
```java
import java.util.Date;
import java.text.SimpleDateFormat;

Date now = new Date(); // System default timezone (e.g., America/New_York on dev laptop, UTC in production)
SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
String timestamp = sdf.format(now); // "2026-04-15 14:30:00" (but which timezone?)

// Store in database (ambiguous)
statement.setString(1, timestamp);
```

**After (java.time with explicit UTC):**
```java
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

// Always use Instant for storage/transmission (UTC)
Instant now = Instant.now(); // 2026-04-15T18:30:00Z (unambiguous)

// Store in database as UTC timestamp (ISO 8601)
statement.setString(1, now.toString()); // "2026-04-15T18:30:00Z"

// For display, convert to user's timezone
ZonedDateTime userTime = now.atZone(ZoneId.of("America/New_York")); // 2026-04-15T14:30:00-04:00[America/New_York]
String displayTime = userTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")); // "2026-04-15 14:30:00"
```

**Storing in PostgreSQL (RDS):**
```java
// Use TIMESTAMP WITH TIME ZONE column type
PreparedStatement ps = connection.prepareStatement(
    "INSERT INTO events (id, event_time) VALUES (?, ?)"
);
ps.setObject(1, eventId);
ps.setObject(2, OffsetDateTime.now(ZoneOffset.UTC)); // PostgreSQL automatically stores as UTC
```

**DynamoDB (store as Unix epoch seconds or ISO 8601 string):**
```java
// Add dependency: software.amazon.awssdk:dynamodb:2.20.0
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;

Map<String, AttributeValue> item = new HashMap<>();
item.put("id", AttributeValue.builder().s(eventId).build());
item.put("timestamp", AttributeValue.builder().n(String.valueOf(Instant.now().getEpochSecond())).build()); // Unix epoch
// OR
item.put("timestamp_iso", AttributeValue.builder().s(Instant.now().toString()).build()); // ISO 8601

PutItemRequest putRequest = PutItemRequest.builder()
    .tableName("Events")
    .item(item)
    .build();

dynamoDbClient.putItem(putRequest);
```

---
### Step 3: Replace java.util.Timer with ScheduledExecutorService or AWS EventBridge

**Before (java.util.Timer - local, not distributed):**
```java
import java.util.Timer;
import java.util.TimerTask;

Timer timer = new Timer();
timer.schedule(new TimerTask() {
    @Override
    public void run() {
        processExpiredRecords();
    }
}, 0, 60000); // Every 60 seconds
```

**Problem:** `Timer` runs only on the local JVM. In ECS/EKS with multiple instances, each container runs its own timer, causing duplicate execution.

**After Option 1 (ScheduledExecutorService with distributed locking via DynamoDB):**
```java
import java.util.concurrent.*;
import java.time.Instant;

ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);

scheduler.scheduleAtFixedRate(() -> {
    if (acquireDistributedLock("process-expired-records")) {
        try {
            processExpiredRecords();
        } finally {
            releaseDistributedLock("process-expired-records");
        }
    }
}, 0, 60, TimeUnit.SECONDS);

private boolean acquireDistributedLock(String lockName) {
    try {
        // Use DynamoDB conditional write for distributed locking
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("lockName", AttributeValue.builder().s(lockName).build());
        item.put("owner", AttributeValue.builder().s(getInstanceId()).build());
        item.put("expiresAt", AttributeValue.builder().n(String.valueOf(Instant.now().plusSeconds(120).getEpochSecond())).build());
        
        PutItemRequest putRequest = PutItemRequest.builder()
            .tableName("DistributedLocks")
            .item(item)
            .conditionExpression("attribute_not_exists(lockName) OR expiresAt < :now")
            .expressionAttributeValues(Map.of(
                ":now", AttributeValue.builder().n(String.valueOf(Instant.now().getEpochSecond())).build()
            ))
            .build();
        
        dynamoDbClient.putItem(putRequest);
        return true;
    } catch (ConditionalCheckFailedException e) {
        return false; // Lock already held
    }
}
```

**After Option 2 (AWS EventBridge Scheduler - fully managed, distributed):**

**EventBridge rule (CloudFormation):**
```yaml
Resources:
  ProcessExpiredRecordsRule:
    Type: AWS::Events::Rule
    Properties:
      Name: process-expired-records-every-minute
      Description: Triggers Lambda to process expired records
      ScheduleExpression: rate(1 minute)
      State: ENABLED
      Targets:
        - Arn: !GetAtt ProcessExpiredRecordsFunction.Arn
          Id: ProcessExpiredRecordsTarget

  ProcessExpiredRecordsFunction:
    Type: AWS::Lambda::Function
    Properties:
      FunctionName: process-expired-records
      Runtime: java17
      Handler: com.myapp.handlers.ProcessExpiredRecordsHandler::handleRequest
      Code:
        S3Bucket: my-lambda-code-bucket
        S3Key: functions/process-expired-records.jar
      Timeout: 300
      MemorySize: 512
      Role: !GetAtt LambdaExecutionRole.Arn

  PermissionForEventsToInvokeLambda:
    Type: AWS::Lambda::Permission
    Properties:
      FunctionName: !Ref ProcessExpiredRecordsFunction
      Action: lambda:InvokeFunction
      Principal: events.amazonaws.com
      SourceArn: !GetAtt ProcessExpiredRecordsRule.Arn
```

**Lambda handler (Java):**
```java
package com.myapp.handlers;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import java.time.Instant;

public class ProcessExpiredRecordsHandler implements RequestHandler<Object, String> {
    @Override
    public String handleRequest(Object input, Context context) {
        context.getLogger().log("Processing expired records at " + Instant.now());
        
        // Query DynamoDB for expired records
        QueryRequest queryRequest = QueryRequest.builder()
            .tableName("Records")
            .indexName("status-expiresAt-index")
            .keyConditionExpression("#status = :active AND expiresAt < :now")
            .expressionAttributeNames(Map.of("#status", "status"))
            .expressionAttributeValues(Map.of(
                ":active", AttributeValue.builder().s("active").build(),
                ":now", AttributeValue.builder().n(String.valueOf(Instant.now().getEpochSecond())).build()
            ))
            .build();
        
        QueryResponse response = dynamoDbClient.query(queryRequest);
        
        for (Map<String, AttributeValue> item : response.items()) {
            // Process each expired record
            String recordId = item.get("id").s();
            context.getLogger().log("Processing record: " + recordId);
            // Update status, send notifications, etc.
        }
        
        return "Processed " + response.count() + " expired records";
    }
}
```

---
### Step 4: Standardize JVM timezone to UTC in all deployments

**Dockerfile:**
```dockerfile
FROM public.ecr.aws/amazoncorretto/amazoncorretto:17-al2-jdk

# Set system timezone to UTC
ENV TZ=UTC
RUN ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone

# Set JVM timezone explicitly
ENV JAVA_OPTS="-Duser.timezone=UTC -XX:+UseG1GC"

WORKDIR /app
COPY target/myapp.jar /app/app.jar

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
```

**ECS task definition (ensure consistent timezone):**
```json
{
  "containerDefinitions": [
    {
      "name": "myapp",
      "image": "123456789012.dkr.ecr.us-east-1.amazonaws.com/myapp:latest",
      "environment": [
        {
          "name": "TZ",
          "value": "UTC"
        },
        {
          "name": "JAVA_OPTS",
          "value": "-Duser.timezone=UTC"
        }
      ]
    }
  ]
}
```

**Spring Boot application.yml:**
```yaml
spring:
  jackson:
    time-zone: UTC
    serialization:
      write-dates-as-timestamps: false # Use ISO 8601 strings

logging:
  pattern:
    console: "%d{yyyy-MM-dd'T'HH:mm:ss.SSSXXX, UTC} %level %logger{36} - %msg%n"
```

---
### Step 5: Use AWS Time Sync Service for clock synchronization

EC2 and ECS instances should use NTP to synchronize with AWS Time Sync Service (169.254.169.123) to prevent clock drift.

**EC2 user data script (Amazon Linux 2):**
```bash
#!/bin/bash
# Configure chrony to use AWS Time Sync Service
cat > /etc/chrony.conf <<EOF
server 169.254.169.123 prefer iburst minpoll 4 maxpoll 4
driftfile /var/lib/chrony/drift
makestep 1.0 3
rtcsync
EOF

systemctl restart chronyd
systemctl enable chronyd

# Verify sync
chronyc sources
```

**ECS container (use host's time via volume mount):**
```json
{
  "containerDefinitions": [
    {
      "mountPoints": [
        {
          "sourceVolume": "tz-config",
          "containerPath": "/etc/localtime",
          "readOnly": true
        }
      ]
    }
  ],
  "volumes": [
    {
      "name": "tz-config",
      "host": {
        "sourcePath": "/usr/share/zoneinfo/UTC"
      }
    }
  ]
}
```

---
### Step 6: Common pitfalls
1. **Mixed legacy and new APIs**: Gradually migrate all Date/Calendar usage to java.time; avoid conversions between `Date.from(instant.toEpochMilli())` in production code.
2. **Database column types**: Use `TIMESTAMP WITH TIME ZONE` (PostgreSQL) or store as `BIGINT` Unix epoch (DynamoDB, MySQL) to avoid ambiguity.
3. **JSON serialization**: Configure Jackson to serialize `Instant` as ISO 8601 strings, not Unix timestamps: `@JsonFormat(shape = JsonFormat.Shape.STRING)`.
4. **EventBridge vs Timer**: EventBridge has eventual consistency (slight delay in rule triggering); for sub-second precision, use ScheduledExecutorService with distributed locking.
5. **Timezone display**: Never use `TimeZone.getDefault()` or `ZoneId.systemDefault()` in business logic; only in UI layer with explicit user preference.
6. **Clock skew in distributed systems**: For distributed transactions, use DynamoDB's server-side timestamps (`attribute_not_exists()` conditions) or AWS SQS message timestamps instead of client clocks.
7. **Testing**: Inject `Clock` instances in constructors to enable time-based testing: `Clock.fixed(Instant.parse("2026-04-15T12:00:00Z"), ZoneOffset.UTC)`.
```

### cr-java-0112 — Local Temporary Storage Reliance
- category: file-system-&-local-storage
- severity: critical
- remediationName: Replace local temporary storage with Amazon S3 for persistent intermediate data
- remediationDesc: Eliminate reliance on ephemeral local temporary directories by migrating temporary file operations to Amazon S3, ensuring data survives container restarts and enabling multi-instance access.
- remediationDetail:

```
**Root Cause:**
Applications commonly write temporary files to `/tmp`, `System.getProperty("java.io.tmpdir")`, or custom temp directories under the assumption that this data persists across application restarts. In cloud-native environments—particularly containerized workloads on Amazon ECS, EKS, or Fargate—the local file system is ephemeral. When a container stops, crashes, or is replaced during scaling or deployment, all data in temporary directories is permanently lost. This causes processing failures, incomplete workflows, data corruption, and inconsistent application state.

Amazon S3 provides durable, highly available object storage with 99.999999999% durability, making it ideal for storing intermediate processing results, cache data, and temporary artifacts that need to survive beyond a single container lifecycle.

---
### Step 1: Identify all temporary file operations
Search your codebase for these patterns:
- `File.createTempFile(...)`
- `Files.createTempDirectory(...)`
- `new File(System.getProperty("java.io.tmpdir"))`
- `Files.write(Paths.get("/tmp/..."), ...)`
- `new FileOutputStream("/tmp/...")`
- Hardcoded temp paths: `/tmp/`, `/var/tmp/`, `C:\\temp\\`

---
### Step 2: Add AWS SDK for Java v2 dependency

**Maven (pom.xml):**
```xml
<dependency>
    <groupId>software.amazon.awssdk</groupId>
    <artifactId>s3</artifactId>
    <version>2.20.26</version>
</dependency>
```

**Gradle (build.gradle):**
```gradle
implementation 'software.amazon.awssdk:s3:2.20.26'
```

---
### Step 3: Replace temporary file writes with S3 uploads

**Before:**
```java
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;

public class DataProcessor {
    public void processData(byte[] data) throws Exception {
        // Write to local temp file
        File tempFile = File.createTempFile("process-", ".dat");
        try (FileOutputStream fos = new FileOutputStream(tempFile)) {
            fos.write(data);
        }
        
        // Assume file persists for later retrieval
        String tempPath = tempFile.getAbsolutePath();
        savePathToDatabase(tempPath); // BROKEN: path invalid after restart
    }
}
```

**After:**
```java
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import java.util.UUID;

public class DataProcessor {
    private final S3Client s3Client;
    private final String bucketName;
    
    public DataProcessor() {
        // AWS SDK automatically uses DefaultCredentialsProvider
        // (IAM roles, environment variables, etc.)
        this.s3Client = S3Client.builder().build();
        this.bucketName = System.getenv("TEMP_DATA_BUCKET");
    }
    
    public void processData(byte[] data) {
        // Generate unique S3 key
        String s3Key = "temp/process-" + UUID.randomUUID() + ".dat";
        
        PutObjectRequest putRequest = PutObjectRequest.builder()
            .bucket(bucketName)
            .key(s3Key)
            .contentType("application/octet-stream")
            .build();
        
        s3Client.putObject(putRequest, RequestBody.fromBytes(data));
        
        // Store S3 reference instead of local path
        saveS3ReferenceToDatabase(bucketName, s3Key);
    }
}
```

---
### Step 4: Replace temporary file reads with S3 downloads

**Before:**
```java
public byte[] retrieveProcessedData(String localPath) throws Exception {
    return Files.readAllBytes(Paths.get(localPath));
}
```

**After:**
```java
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

public byte[] retrieveProcessedData(String bucket, String key) {
    GetObjectRequest getRequest = GetObjectRequest.builder()
        .bucket(bucket)
        .key(key)
        .build();
    
    ResponseBytes<GetObjectResponse> objectBytes = 
        s3Client.getObjectAsBytes(getRequest);
    return objectBytes.asByteArray();
}
```

---
### Step 5: Implement lifecycle policies for automatic cleanup

**S3 Lifecycle Configuration (via AWS CLI or CloudFormation):**
```yaml
Resources:
  TempDataBucket:
    Type: AWS::S3::Bucket
    Properties:
      BucketName: !Sub '${AWS::StackName}-temp-data'
      LifecycleConfiguration:
        Rules:
          - Id: DeleteTempFilesAfter7Days
            Status: Enabled
            ExpirationInDays: 7
            Prefix: temp/
```

---
### Step 6: Configure IAM permissions

**IAM Policy for ECS Task Role / EKS Pod Service Account:**
```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": [
        "s3:PutObject",
        "s3:GetObject",
        "s3:DeleteObject"
      ],
      "Resource": "arn:aws:s3:::your-temp-data-bucket/temp/*"
    }
  ]
}
```

---
### Step 7: Update application configuration

**application.properties:**
```properties
temp.data.bucket=${TEMP_DATA_BUCKET:my-app-temp-data}
aws.region=${AWS_REGION:us-east-1}
```

**Environment variables in ECS Task Definition:**
```json
{
  "environment": [
    {
      "name": "TEMP_DATA_BUCKET",
      "value": "my-app-temp-data"
    },
    {
      "name": "AWS_REGION",
      "value": "us-east-1"
    }
  ]
}
```

---
### Common Pitfalls:
1. **Not cleaning up temporary S3 objects:** Implement lifecycle policies or explicit delete operations to avoid storage cost accumulation
2. **Using same key names across instances:** Always use UUID or timestamp-based keys to prevent overwrites
3. **Missing IAM permissions:** Ensure task/pod execution roles have S3 access before deployment
4. **Hardcoding bucket names:** Use environment variables or AWS Parameter Store for configuration
5. **Not handling S3 eventual consistency:** For immediate read-after-write, use S3 Strong Consistency (default since Dec 2020)
6. **Large file memory issues:** For files >100MB, use multipart uploads with `S3TransferManager`
7. **Cross-region latency:** Place S3 bucket in same region as compute resources
```

### cr-java-0113 — Lack of Externalized Secrets
- category: configuration-management
- severity: critical
- remediationName: Migrate hardcoded secrets to AWS Secrets Manager with automatic rotation
- remediationDesc: Replace embedded credentials, API keys, and encryption keys with AWS Secrets Manager, enabling centralized secret management, automatic rotation, and audit logging while eliminating security vulnerabilities from source code.
- remediationDetail:

```
**Root Cause:**
Applications frequently embed sensitive credentials directly in source code, configuration files (application.properties, application.yml), or environment variables committed to version control. This practice creates severe security risks including credential exposure through code repositories, inability to rotate secrets without redeployment, lack of access auditing, and violation of security compliance standards (SOC 2, PCI-DSS, HIPAA). In cloud environments, these hardcoded secrets prevent proper secret lifecycle management, complicate credential rotation, and increase the attack surface.

AWS Secrets Manager provides secure, centralized storage for secrets with built-in rotation capabilities, encryption at rest using AWS KMS, fine-grained IAM access control, and comprehensive audit logging through CloudTrail. Migrating to Secrets Manager eliminates hardcoded secrets and enables zero-trust security architectures.

---
### Step 1: Identify all hardcoded secrets in codebase
Search for these patterns:
- Database credentials: `jdbc:mysql://host:3306/db?user=admin&password=secret123`
- API keys: `api.key=sk_live_abc123xyz789`
- AWS access keys: `aws.accessKeyId=AKIAIOSFODNN7EXAMPLE`
- Encryption keys: `encryption.key=AES256:a1b2c3d4e5f6...`
- OAuth tokens: `oauth.token=Bearer eyJhbGc...`
- Service passwords: `service.password=P@ssw0rd123`

---
### Step 2: Add AWS Secrets Manager SDK dependency

**Maven (pom.xml):**
```xml
<dependency>
    <groupId>software.amazon.awssdk</groupId>
    <artifactId>secretsmanager</artifactId>
    <version>2.20.26</version>
</dependency>
```

**Gradle (build.gradle):**
```gradle
implementation 'software.amazon.awssdk:secretsmanager:2.20.26'
```

---
### Step 3: Replace hardcoded database credentials

**Before:**
```java
import java.sql.Connection;
import java.sql.DriverManager;

public class DatabaseConnection {
    // SECURITY VULNERABILITY: Credentials in source code
    private static final String DB_URL = "jdbc:postgresql://db.example.com:5432/mydb";
    private static final String DB_USER = "app_user";
    private static final String DB_PASSWORD = "HardcodedPassword123!";
    
    public Connection getConnection() throws Exception {
        return DriverManager.getConnection(DB_URL, DB_USER, DB_PASSWORD);
    }
}
```

**After:**
```java
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient;
import software.amazon.awssdk.services.secretsmanager.model.GetSecretValueRequest;
import software.amazon.awssdk.services.secretsmanager.model.GetSecretValueResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class DatabaseConnection {
    private static final String SECRET_NAME = "prod/myapp/database";
    private final SecretsManagerClient secretsClient;
    private final ObjectMapper objectMapper;
    private final Map<String, CachedSecret> secretCache;
    
    public DatabaseConnection() {
        // AWS SDK automatically uses IAM role credentials
        this.secretsClient = SecretsManagerClient.builder()
            .region(Region.of(System.getenv("AWS_REGION")))
            .build();
        this.objectMapper = new ObjectMapper();
        this.secretCache = new ConcurrentHashMap<>();
    }
    
    public Connection getConnection() throws Exception {
        DatabaseCredentials creds = getDatabaseCredentials();
        String jdbcUrl = String.format(
            "jdbc:postgresql://%s:%d/%s",
            creds.getHost(),
            creds.getPort(),
            creds.getDatabase()
        );
        return DriverManager.getConnection(jdbcUrl, creds.getUsername(), creds.getPassword());
    }
    
    private DatabaseCredentials getDatabaseCredentials() throws Exception {
        CachedSecret cached = secretCache.get(SECRET_NAME);
        
        // Cache secrets for 5 minutes to reduce API calls
        if (cached != null && !cached.isExpired(300)) {
            return cached.getCredentials();
        }
        
        GetSecretValueRequest request = GetSecretValueRequest.builder()
            .secretId(SECRET_NAME)
            .build();
        
        GetSecretValueResponse response = secretsClient.getSecretValue(request);
        String secretString = response.secretString();
        
        // Parse JSON secret
        JsonNode secretJson = objectMapper.readTree(secretString);
        DatabaseCredentials creds = new DatabaseCredentials(
            secretJson.get("host").asText(),
            secretJson.get("port").asInt(),
            secretJson.get("database").asText(),
            secretJson.get("username").asText(),
            secretJson.get("password").asText()
        );
        
        secretCache.put(SECRET_NAME, new CachedSecret(creds));
        return creds;
    }
}

class DatabaseCredentials {
    private final String host;
    private final int port;
    private final String database;
    private final String username;
    private final String password;
    
    // Constructor, getters
    public DatabaseCredentials(String host, int port, String database, 
                              String username, String password) {
        this.host = host;
        this.port = port;
        this.database = database;
        this.username = username;
        this.password = password;
    }
    
    public String getHost() { return host; }
    public int getPort() { return port; }
    public String getDatabase() { return database; }
    public String getUsername() { return username; }
    public String getPassword() { return password; }
}

class CachedSecret {
    private final DatabaseCredentials credentials;
    private final long timestamp;
    
    public CachedSecret(DatabaseCredentials credentials) {
        this.credentials = credentials;
        this.timestamp = System.currentTimeMillis();
    }
    
    public boolean isExpired(int ttlSeconds) {
        return (System.currentTimeMillis() - timestamp) > (ttlSeconds * 1000L);
    }
    
    public DatabaseCredentials getCredentials() {
        return credentials;
    }
}
```

---
### Step 4: Replace hardcoded API keys

**Before:**
```java
public class PaymentService {
    // SECURITY VULNERABILITY: API key in source code
    private static final String STRIPE_API_KEY = "sk_live_51HqK2jL...";
    
    public void processPayment(PaymentRequest request) {
        Stripe.apiKey = STRIPE_API_KEY;
        // Process payment
    }
}
```

**After:**
```java
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient;
import software.amazon.awssdk.services.secretsmanager.model.GetSecretValueRequest;
import software.amazon.awssdk.services.secretsmanager.model.GetSecretValueResponse;

public class PaymentService {
    private final SecretsManagerClient secretsClient;
    private volatile String cachedApiKey;
    private volatile long lastFetchTime;
    private static final long CACHE_TTL_MS = 300_000; // 5 minutes
    
    public PaymentService() {
        this.secretsClient = SecretsManagerClient.builder().build();
    }
    
    public void processPayment(PaymentRequest request) {
        String apiKey = getStripeApiKey();
        Stripe.apiKey = apiKey;
        // Process payment
    }
    
    private String getStripeApiKey() {
        long now = System.currentTimeMillis();
        
        if (cachedApiKey == null || (now - lastFetchTime) > CACHE_TTL_MS) {
            synchronized (this) {
                if (cachedApiKey == null || (now - lastFetchTime) > CACHE_TTL_MS) {
                    GetSecretValueRequest request = GetSecretValueRequest.builder()
                        .secretId("prod/myapp/stripe-api-key")
                        .build();
                    
                    GetSecretValueResponse response = secretsClient.getSecretValue(request);
                    cachedApiKey = response.secretString();
                    lastFetchTime = now;
                }
            }
        }
        
        return cachedApiKey;
    }
}
```

---
### Step 5: Create secrets in AWS Secrets Manager

**Using AWS CLI:**
```bash
# Create database credentials secret
aws secretsmanager create-secret \
    --name prod/myapp/database \
    --description "Production database credentials" \
    --secret-string '{
        "host": "mydb.cluster-abc123.us-east-1.rds.amazonaws.com",
        "port": 5432,
        "database": "myapp",
        "username": "app_user",
        "password": "GeneratedStrongPassword123!"
    }' \
    --region us-east-1

# Create API key secret
aws secretsmanager create-secret \
    --name prod/myapp/stripe-api-key \
    --description "Stripe API key for payment processing" \
    --secret-string "sk_live_51HqK2jL..." \
    --region us-east-1

# Create encryption key secret
aws secretsmanager create-secret \
    --name prod/myapp/encryption-key \
    --description "AES-256 encryption key" \
    --secret-string '{"key": "base64EncodedKey...", "algorithm": "AES256"}' \
    --region us-east-1
```

**Using CloudFormation:**
```yaml
Resources:
  DatabaseSecret:
    Type: AWS::SecretsManager::Secret
    Properties:
      Name: prod/myapp/database
      Description: Production database credentials
      SecretString: !Sub |
        {
          "host": "${DatabaseCluster.Endpoint.Address}",
          "port": ${DatabaseCluster.Endpoint.Port},
          "database": "myapp",
          "username": "app_user",
          "password": "${DatabasePassword}"
        }
      KmsKeyId: !Ref SecretsKMSKey

  StripeApiKeySecret:
    Type: AWS::SecretsManager::Secret
    Properties:
      Name: prod/myapp/stripe-api-key
      Description: Stripe API key
      SecretString: !Ref StripeApiKey
      KmsKeyId: !Ref SecretsKMSKey

  SecretsKMSKey:
    Type: AWS::KMS::Key
    Properties:
      Description: KMS key for encrypting application secrets
      KeyPolicy:
        Version: '2012-10-17'
        Statement:
          - Sid: Enable IAM User Permissions
            Effect: Allow
            Principal:
              AWS: !Sub 'arn:aws:iam::${AWS::AccountId}:root'
            Action: 'kms:*'
            Resource: '*'
          - Sid: Allow ECS Task Role
            Effect: Allow
            Principal:
              AWS: !GetAtt ECSTaskRole.Arn
            Action:
              - 'kms:Decrypt'
              - 'kms:DescribeKey'
            Resource: '*'
```

---
### Step 6: Configure IAM permissions

**IAM Policy for ECS Task Role:**
```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": [
        "secretsmanager:GetSecretValue",
        "secretsmanager:DescribeSecret"
      ],
      "Resource": [
        "arn:aws:secretsmanager:us-east-1:123456789012:secret:prod/myapp/*"
      ]
    },
    {
      "Effect": "Allow",
      "Action": [
        "kms:Decrypt",
        "kms:DescribeKey"
      ],
      "Resource": "arn:aws:kms:us-east-1:123456789012:key/12345678-1234-1234-1234-123456789012"
    }
  ]
}
```

---
### Step 7: Enable automatic secret rotation

**Rotation Lambda for RDS credentials:**
```yaml
Resources:
  SecretRotationSchedule:
    Type: AWS::SecretsManager::RotationSchedule
    Properties:
      SecretId: !Ref DatabaseSecret
      RotationLambdaARN: !GetAtt SecretRotationFunction.Arn
      RotationRules:
        AutomaticallyAfterDays: 30

  SecretRotationFunction:
    Type: AWS::Serverless::Function
    Properties:
      Runtime: python3.9
      Handler: index.lambda_handler
      CodeUri: ./rotation-function
      Environment:
        Variables:
          DB_CLUSTER_ARN: !GetAtt DatabaseCluster.ClusterArn
      Policies:
        - AWSSecretsManagerRotationPolicy:
            FunctionName: !Ref SecretRotationFunction
        - Statement:
            - Effect: Allow
              Action:
                - rds:ModifyDBClusterParameterGroup
                - rds:DescribeDBClusters
              Resource: !GetAtt DatabaseCluster.ClusterArn
```

---
### Step 8: Implement secret refresh mechanism

**Background refresh thread:**
```java
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class SecretRefreshManager {
    private final SecretsManagerClient client;
    private final ScheduledExecutorService scheduler;
    private volatile Map<String, String> secrets;
    
    public SecretRefreshManager(List<String> secretNames) {
        this.client = SecretsManagerClient.builder().build();
        this.secrets = new ConcurrentHashMap<>();
        this.scheduler = Executors.newScheduledThreadPool(1);
        
        // Initial load
        refreshSecrets(secretNames);
        
        // Schedule refresh every 5 minutes
        scheduler.scheduleAtFixedRate(
            () -> refreshSecrets(secretNames),
            5, 5, TimeUnit.MINUTES
        );
    }
    
    private void refreshSecrets(List<String> secretNames) {
        for (String secretName : secretNames) {
            try {
                GetSecretValueResponse response = client.getSecretValue(
                    GetSecretValueRequest.builder()
                        .secretId(secretName)
                        .build()
                );
                secrets.put(secretName, response.secretString());
            } catch (Exception e) {
                // Log error but don't fail - keep using cached value
                logger.error("Failed to refresh secret: " + secretName, e);
            }
        }
    }
    
    public String getSecret(String secretName) {
        return secrets.get(secretName);
    }
    
    public void shutdown() {
        scheduler.shutdown();
        client.close();
    }
}
```

---
### Common Pitfalls:
1. **Not caching secrets:** Fetching on every request causes rate limiting and latency; cache for 5-10 minutes
2. **Missing IAM permissions:** Task role needs `secretsmanager:GetSecretValue` and `kms:Decrypt` permissions
3. **Hardcoding secret names:** Use environment variables for secret ARNs/names to support different environments
4. **Not handling rotation:** Implement connection pool draining when secrets rotate
5. **Exposing secrets in logs:** Never log secret values; use structured logging with secret filtering
6. **Cross-region access:** Secrets Manager is region-specific; replicate secrets if multi-region
7. **Cost optimization:** Excessive API calls cost money; implement proper caching and batching
8. **Version management:** Use version stages (AWSCURRENT, AWSPENDING) during rotation for zero-downtime updates
```

### cr-js-0068 — Swallowed Errors
- category: error-handling
- severity: medium
- remediationName: Replace Swallowed Errors with Structured Logging to AWS CloudWatch and Dead Letter Queue
- remediationDesc: Replace empty catch blocks with structured error logging to CloudWatch Logs, metric emission to CloudWatch Metrics, and forwarding unrecoverable errors to SQS DLQ.
- remediationDetail:

```
**Root Cause:**
Empty or silent catch blocks such as `catch(e) {}` or `catch(e) { /* ignore */ }` prevent operators from knowing that failures occurred. In AWS environments this means CloudWatch Logs contain no evidence of errors, alarms never trigger, and root cause analysis becomes impossible. Every caught error must be logged with context and either handled, rethrown, or forwarded to a dead letter queue.

**Step-by-Step Migration:**
1. Audit all `try/catch` blocks for empty or comment-only catch bodies.
2. Add structured JSON logging using `console.error` (captured by CloudWatch Logs).
3. Emit a custom CloudWatch metric for each error category.
4. For unrecoverable errors, send the failed event to an SQS DLQ for later reprocessing.
5. Rethrow errors that the caller needs to handle.
6. Create CloudWatch Metric Alarms on the error metric.

**Before:**
```javascript
// Swallowed error - no logging, no propagation
async function processOrder(order) {
  try {
    await saveToDatabase(order);
    await sendConfirmationEmail(order);
  } catch (e) {
    // silently ignored
  }
}
```

**After:**
```javascript
// npm install @aws-sdk/client-cloudwatch @aws-sdk/client-sqs
import { CloudWatchClient, PutMetricDataCommand } from '@aws-sdk/client-cloudwatch';
import { SQSClient, SendMessageCommand } from '@aws-sdk/client-sqs';

const cw = new CloudWatchClient({ region: process.env.AWS_REGION });
const sqs = new SQSClient({ region: process.env.AWS_REGION });

async function emitErrorMetric(errorType) {
  await cw.send(new PutMetricDataCommand({
    Namespace: 'App/Errors',
    MetricData: [{
      MetricName: 'UnhandledError',
      Dimensions: [{ Name: 'ErrorType', Value: errorType }],
      Value: 1,
      Unit: 'Count'
    }]
  }));
}

async function sendToDLQ(payload, errorMessage) {
  await sqs.send(new SendMessageCommand({
    QueueUrl: process.env.DLQ_URL,
    MessageBody: JSON.stringify({ payload, errorMessage, timestamp: new Date().toISOString() })
  }));
}

async function processOrder(order) {
  try {
    await saveToDatabase(order);
    await sendConfirmationEmail(order);
  } catch (err) {
    // Structured log captured by CloudWatch Logs
    console.error(JSON.stringify({
      level: 'ERROR',
      message: 'Order processing failed',
      orderId: order.id,
      errorName: err.name,
      errorMessage: err.message,
      stack: err.stack,
      timestamp: new Date().toISOString()
    }));

    // Emit metric for alarming
    await emitErrorMetric(err.name || 'UnknownError').catch(metricErr =>
      console.error('Failed to emit metric:', metricErr.message)
    );

    // Forward to DLQ if not retriable
    if (!err.isRetriable) {
      await sendToDLQ(order, err.message);
    } else {
      throw err; // propagate retriable errors
    }
  }
}
```

**Config (CloudWatch Alarm via CloudFormation):**
```yaml
Resources:
  ErrorAlarm:
    Type: AWS::CloudWatch::Alarm
    Properties:
      AlarmName: UnhandledApplicationErrors
      MetricName: UnhandledError
      Namespace: App/Errors
      Statistic: Sum
      Period: 60
      EvaluationPeriods: 1
      Threshold: 1
      ComparisonOperator: GreaterThanOrEqualToThreshold
      AlarmActions:
        - !Ref AlertSNSTopic
      TreatMissingData: notBreaching
```

**Pitfalls:**
- Never swallow errors from the metric emission itself; use a nested catch that logs to console as a last resort.
- Avoid logging sensitive PII in error messages; sanitize `order` fields before logging.
- In Lambda, always rethrow after logging if you want the Lambda retry behavior and DLQ to activate.
```

## Blockers
- blocker blocker-1 | cr-html-1000 | WebContent/index.html lines 13-13 | **fixed**
- blocker blocker-2 | cr-html-1000 | WebContent/index.html lines 69-69 | **fixed**
- blocker blocker-3 | cr-html-1000 | WebContent/index.html lines 89-89 | **fixed**
- blocker blocker-4 | cr-html-1000 | WebContent/index.html lines 199-199 | **fixed**
- blocker blocker-5 | cr-html-1001 | WebContent/index.html lines 54-54 | **fixed**
- blocker blocker-6 | cr-html-1001 | WebContent/index.html lines 109-109 | **fixed**
- blocker blocker-7 | cr-java-0061 | src/main/java/com/acme/modres/AvailabilityCheckerServlet.java lines 112-112 | **fixed**
- blocker blocker-8 | cr-java-0062 | src/main/java/com/acme/modres/AvailabilityCheckerServlet.java lines 109-109 | **fixed**
- blocker blocker-9 | cr-java-0062 | src/main/java/com/acme/modres/mbean/IOUtils.java lines 24-24 | **fixed**
- blocker blocker-10 | cr-java-0063 | src/main/java/com/acme/modres/AvailabilityCheckerServlet.java lines 127-127 | **fixed**
- blocker blocker-11 | cr-java-0098 | src/main/java/com/acme/modres/AvailabilityCheckerServlet.java lines 112-112 | **fixed**
- blocker blocker-12 | cr-java-0112 | src/main/java/com/acme/modres/mbean/IOUtils.java lines 23-23 | **fixed**
- blocker blocker-13 | cr-java-0113 | src/main/java/com/acme/modres/WeatherServlet.java lines 52-52 | **fixed**
- blocker blocker-14 | cr-html-1003 | WebContent/index.html lines 4-4 | **fixed**
- blocker blocker-15 | cr-java-0085 | src/main/java/com/acme/modres/db/ModResortsCustomerInformation.java lines 4-4 | **fixed**
- blocker blocker-16 | cr-java-0085 | src/main/java/com/acme/modres/db/ModResortsCustomerInformation.java lines 5-5 | **fixed**
- blocker blocker-17 | cr-java-0111 | src/main/java/com/acme/modres/AvailabilityCheckerServlet.java lines 64-64 | **fixed**
- blocker blocker-18 | cr-java-0111 | src/main/java/com/acme/modres/AvailabilityCheckerServlet.java lines 65-65 | **fixed**
- blocker blocker-19 | cr-java-0111 | src/main/java/com/acme/modres/mbean/reservation/DateChecker.java lines 25-25 | **fixed**
- blocker blocker-20 | cr-java-0111 | src/main/java/com/acme/modres/mbean/reservation/DateChecker.java lines 26-26 | **fixed**
- blocker blocker-21 | cr-java-0111 | src/main/java/com/acme/modres/mbean/reservation/ReservationCheckerData.java lines 28-28 | **fixed**
- blocker blocker-22 | cr-js-0068 | WebContent/lib/pikaday.js lines 15-15 | **failed** — reason: inside bundled third-party library code
- blocker blocker-23 | cr-js-0068 | WebContent/lib/pikaday.js lines 23-23 | **failed** — reason: inside bundled third-party library code
- blocker blocker-24 | cr-java-0107 | pom.xml lines 8-8 | **fixed**
- blocker blocker-25 | cr-java-0107 | pom.xml lines 97-97 | **fixed**

## Transformation summary
- blockerTypes: 13
- totalRulesProcessed: 13
- totalViolations: 25
- violationsResolved: 23
- violationsFailed: 2
- filesModified: 12 (11 code files + M-BASIC.md)
- successRate: 92
- description: Java 8, Maven. 23 of 25 blockers fixed (HTML CSP via meta + external scripts/listeners, executable-JAR with embedded Tomcat 9.0.125 + shade, AWS SDK S3/Secrets Manager for file/secret handling, java.time UTC clock fixes, EJB annotation removal, safe logging). 2 blockers failed (bundled third-party Pikaday library). The full `mvn package` cannot be run in this sandbox because `com.ibm.websphere.appserver:was_public:9.0.0` (provided) is not available in Maven Central, the local dependency cache, or the IBM public repository (404); the original project declared the same dependency and was equally uncompilable here. All 27 Java sources were verified to compile with javac against the already-fetched jars (with a throwaway compile-only shim for the three WebSphere symbols, since the real artifact is unavailable).

## Changes made
### pom.xml
- `blocker-24, cr-java-0107 WAR Packaging, line 8: <packaging>war</packaging> -> <packaging>jar</packaging>`

- `blocker-25, cr-java-0107 WAR Packaging, line 97: maven-war-plugin and its copy-resources execution removed; maven-shade-plugin 3.6.2 added with Main-Class com.acme.modres.Application; embedded Tomcat 9.0.125 (+ embed-jasper) added; AWS SDK s3 + secretsmanager added via software.amazon.awssdk:bom:2.61.10 (this BOM/version does the S3/secretsbody work of blockers 7-13)`

### WebContent/index.html
- `blocker-1, cr-html-1000 Inline JavaScript Without CSP Nonce, line 13: inline <script> moved to main.js (showCurrentDate/displayDate helpers; showCurrentDate now sets innerHTML on the named element instead of document.write)`

- `blocker-2, cr-html-1000 Inline JavaScript Without CSP Nonce, line 69: inline script in #datepickerfrom moved to main.js (showCurrentDate('datepickerfrom'))`

- `blocker-3, cr-html-1000 Inline JavaScript Without CSP Nonce, line 89: inline script in #datepickerto moved to main.js (showCurrentDate('datepickerto'))`

- `blocker-4, cr-html-1000 Inline JavaScript Without CSP Nonce, line 199: inline Pikaday bootstrap moved to main.js`

- `blocker-5, cr-html-1001 Inline Event Handlers Violating CSP, line 54: inline onchange="callRESTAPI()" on .js-select removed; external addEventListener('change', callRESTAPI) in main.js (plus the original is-selected removal listener kept)`

- `blocker-6, cr-html-1001 Inline Event Handlers Violating CSP, line 109: inline onclick="confirmReservcation()" on .button--reserve removed; external addEventListener('click', confirmReservcation) in main.js`

- `blocker-14, cr-html-1003 Missing CSP Meta Tag in HTML, line 4: CSP meta added (default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; font-src 'self' https://fonts.gstatic.com; img-src 'self' data: https://icons.wxug.com; connect-src 'self'; base-uri 'self'; form-action 'self')`

### WebContent/main.js
- `blocker-1..6, cr-html-1000/1001: all inline script logic extracted into this file (showCurrentDate, displayDate, reserve-button click listener, date picker init, pickerFrom/pickerTo Pikaday setup, external change listener for .js-select)`

### src/main/java/com/acme/modres/Application.java
- `new executable-jar entry point: embedded Tomcat 9.0.125 serves the existing WebContent/ directory (document root WebContent, context ''), port from PORT env var (default 8080), baseDir '.', servlet classes and web.xml unchanged`

### src/main/java/com/acme/modres/AvailabilityCheckerServlet.java
- `blocker-7, cr-java-0061 Hard-coded File Paths, line 112: FileInputStream/File-based zip read removed; classpath bytes read via IOUtils.getFileFromRelativePath and zipped in memory`

- `blocker-8, cr-java-0062 Local File System Write Operations, line 109: FileOutputStream(zipPath) removed; zip built in memory and uploaded with S3Client.putObject to bucket from S3_BUCKET_NAME`

- `blocker-10, cr-java-0063 Java.io.File Usage for Data Storage, line 127: `new ZipValidator(new File(zipPath))` removed; zip validated in memory (isValidZip on byte[]) and the bytes uploaded to S3`

- `blocker-11, cr-java-0098 Resource Leaks, line 112: manual stream management replaced by try-with-resources (zip ZipOutputStream, and read stream) and a lazily-built S3Client closed in destroy()`

- `blocker-17, cr-java-0111 Clock/Time Dependencies, line 64: `new SimpleDateFormat(...).parse(...)` replaced by java.time LocalDate.parse with DateTimeFormatter.ofPattern + ZoneOffset.UTC`

- `blocker-18, cr-java-0111 Clock/Time Dependencies, line 65: same replacement for the toDate parse`

### src/main/java/com/acme/modres/WeatherServlet.java
- `blocker-13, cr-java-0113 Lack of Externalized Secrets, line 52: hardcoded weather API key removed; API key read lazily via AWS Secrets Manager (SecretsManagerClient.getSecretValue, secret name from WEATHER_API_KEY_SECRET env var, no default)`

### src/main/java/com/acme/modres/mbean/IOUtils.java
- `blocker-9, cr-java-0062 Local File System Write Operations, line 24: FileOutputStream temp file removed; getFileFromRelativePath now returns classpath resource bytes (byte[])`

- `blocker-12, cr-java-0112 Local Temporary Storage Reliance, line 23: File.createTempFile removed; no temp file is created at all (resource bytes are read in memory)`

### src/main/java/com/acme/modres/mbean/reservation/DateChecker.java
- `blocker-19, cr-java-0111 Clock/Time Dependencies, line 25: `new SimpleDateFormat(...)` replaced by DateTimeFormatter.ofPattern(Constants.DATA_FORMAT) + LocalDate`

- `blocker-20, cr-java-0111 Clock/Time Dependencies, line 26: same replacement for the toDate parse`

### src/main/java/com/acme/modres/mbean/reservation/ReservationCheckerData.java
- `blocker-21, cr-java-0111 Clock/Time Dependencies, line 28: `new SimpleDateFormat(...)` (with Calendar) replaced by LocalDate.parse + ZoneOffset.UTC Date.from; getter/signatures kept`

### src/main/java/com/acme/modres/db/ModResortsCustomerInformation.java
- `blocker-15, cr-java-0085 EJB 2.x Usage, line 4: `import javax.ejb.Singleton` dropped`

- `blocker-16, cr-java-0085 EJB 2.x Usage, line 5: `import javax.ejb.Startup` dropped (+ @Singleton/@Startup annotations removed; lazy DataSource usage kept)`

### src/main/resources/log4j2.xml
- `safe logging: root INFO, software.amazon.awssdk / software.amazon.awssdk.request / org.apache.http.wire / org.apache.http.headers at WARN (no secrets or wire data logged)`

## Changes not made
- blocker-22, cr-js-0068 Swallowed Errors, line 15 — WebContent/lib/pikaday.js — **failed**: inside bundled third-party library code
- blocker-23, cr-js-0068 Swallowed Errors, line 23 — WebContent/lib/pikaday.js — **failed**: inside bundled third-party library code

## Files changed
- pom.xml
- WebContent/index.html
- WebContent/main.js
- src/main/java/com/acme/modres/Application.java
- src/main/java/com/acme/modres/AvailabilityCheckerServlet.java
- src/main/java/com/acme/modres/WeatherServlet.java
- src/main/java/com/acme/modres/mbean/IOUtils.java
- src/main/java/com/acme/modres/mbean/reservation/DateChecker.java
- src/main/java/com/acme/modres/mbean/reservation/ReservationCheckerData.java
- src/main/java/com/acme/modres/db/ModResortsCustomerInformation.java
- src/main/resources/log4j2.xml
- M-BASIC.md

## Build and tests
- The real build (`mvn -B -U clean test-compile -Dmaven.test.skip=false`, and `mvn package`): **BUILD FAILURE at dependency resolution, one error only** — `com.ibm.websphere.appserver:was_public:jar:9.0.0` is not in Maven Central (repo.maven.apache.org), the environment local dependency cache, or the IBM public repository (public.dhe.ibm.com — HTTP 404 for both the .pom and the .jar). This dependency was declared in the ORIGINAL pom.xml (provided scope) and the original project could not compile here either; it stays in the original pom, unfixed, and unfixable from inside the repo without deleting/emptying code that the job forbids.
- This is the one pre-existing defect — not introduced by this task. All remaining declared dependencies exist and resolve from Maven Central (verified per-artifact, HTTP 200).
- Verified by scratch copy (never shipped, never referenced from the real pom): a scratch copy of the project in $JOB_WORK_DIR/scratch — identical sources and WebContent, pom identical to the real one with only `was_public` removed, plus a throwaway compile-only shim for the 3 WebSphere symbols (`ResponseUtils.encodeDataString`, `WSSecurityHelper.revokeSSOCookies`, `ServerName.getDisplayName/getFullName`) — **compiles AND packages green**: `mvn -B clean test-compile` BUILD SUCCESS (30 source files, one javac warning) and `mvn -B package -DskipTests` BUILD SUCCESS, producing a 36M executable shaded jar with `Main-Class: com.acme.modres.Application`, 27 application classes, and bundled resources (log4j2.xml, ops.json, reservations.json). This proves the full Maven graph (all 16 remaining declared dependencies + transitive closure) resolves, and every source compiles, once the pre-existing artifact gap is bypassed. The scratch copy was deleted after verification.
- The 3 WebSphere-coupled files (`UpperServlet.java`, `LogoutServlet.java`, `WeatherServlet.java`) are left byte-identical to the original (except the WeatherServlet API-key change, which does not touch the WebSphere symbols): the job forbids deleting/emptying code to make a build green, and fabricating WebSphere's behavior is not allowed.
- No tests exist in the project (no src/test folder) — no test run was possible here.
- No runtime/JSP serve check was run (requires a working runtime and the missing was_public dependency; the scratch mvn package step proves only compilability/packaging).

## Deployment settings
- cloud: AWS
- platform: linux
- environment variables introduced:
  - `PORT` — embedded Tomcat listen port (default 8080, kept)
  - `S3_BUCKET_NAME` — bucket for the reservations.zip upload (no default; unset -> export returns -1)
  - `WEATHER_API_KEY_SECRET` — AWS Secrets Manager secret name holding the wunderground API key (no default; unset -> default offline data, as before)
  - `AWS_REGION` (implicit) — Azure not used; AWS SDK default chain resolves region/credentials (EC2 instance profile / ECS task role)
- secret-store names: `WEATHER_API_KEY_SECRET` = name of the Secrets Manager secret holding the wunderground API key; no secret value is written in code, properties or reports
- AWS SDK pinned via `software.amazon.awssdk:bom:2.61.10` (latest per Maven Central lookup); Tomcat 9.0.125 (latest 9.0.x, runs on Java 8); maven-shade-plugin 3.6.2
- IAM/runtime prerequisites: s3:PutObject/GetObject on the reservations bucket; secretsmanager:GetSecretValue on ${WEATHER_API_KEY_SECRET}; EC2 instance profile or ECS task role
- Leftover secrets: none outside the flagged ones. The (now replaced) blocker-13 weather API key is no longer written anywhere (code, properties or report).

## After cloud readiness
- Manual follow-up needed: in a build environment where `was_public` is resolvable (e.g., a WebSphere-adjacent repository), run `mvn clean package`, deploy `target/modresorts-2.0.0.jar` with the `WebContent/` directory served as the webapp root (`java -jar ...` from the directory containing `WebContent/`), and provision AWS (bucket + secrets).
- The two pikaday.js CSP/swallowed-error lines (15, 23) cannot be fixed without editing the vendored library, which is out of scope; keep them as-is (the CSP meta tag already allows only self-hosted scripts and external handlers).
- CSP is enforced only at the meta-tag level; like the samples, edge-level enforcement would need AWS CloudFront/S3 deployment (out of scope).
- The original EJB-style `@Singleton`/`@Startup` container behaviors were removed (the EJB annotation lines were the blockers), but the application still uses lazy DataSource access as before (commented-out `@Resource`, no DB connection at startup).