# StegoVault Android Project Overview

## 📋 Project Summary
StegoVault is a sophisticated Android application that combines **steganography** (hiding encrypted data in images), **cryptography**, and **secure file sharing** to create a hidden vault application with a calculator front-end. The app supports two vault modes: a real vault and a decoy vault accessible via different PIN codes.

---

## 🏗️ Project Architecture

### Technology Stack
- **Language**: Java 11
- **Target SDK**: Android 34 (API 34)
- **Min SDK**: 24 (Android 7.0)
- **Build System**: Gradle with Kotlin DSL
- **Key Dependencies**:
  - **Room Database**: Local data persistence
  - **AndroidX Material**: UI components
  - **TensorFlow Lite 2.16.1**: AI-powered texture/image synthesis
  - **FileProvider**: Secure file sharing

---

## 📁 Source Code Structure

### Core Modules

```
app/src/main/java/com/example/stegovaultmp/
├── ui/                          # UI Layer (Activities & Adapters)
│   ├── MainActivity.java         # Calculator + Vault PIN entry
│   ├── VaultActivity.java        # Main vault (file list, encryption/decryption)
│   ├── DecoyActivity.java        # Decoy vault (fake vault with dummy data)
│   ├── TrustRingActivity.java    # Secure file sharing via Wi-Fi Direct
│   ├── ReceivedFilesActivity.java# View received files
│   ├── TrustSendFilesActivity.java # Send files to trusted peers
│   ├── SplitKeyFilesActivity.java# Secret sharing (Shamir's Secret Sharing)
│   ├── RecoverKeyActivity.java   # Recover master key from shares
│   ├── ShareActivity.java        # System share dialog
│   └── FileAdapter.java          # RecyclerView adapter for file list
│
├── crypto/                       # Encryption & Key Management
│   ├── CryptoManager.java        # AES-256 GCM encryption/decryption
│   └── SecretSharing.java        # Shamir's Secret Sharing (n-of-k scheme)
│
├── ai/                           # AI & Steganography
│   ├── StegoHelper.java          # LSB steganography (embed/extract encrypted data in images)
│   ├── TextureSynthesizer.java   # Generate synthetic textures as cover images
│   └── TFLiteManager.java        # TensorFlow Lite model inference (StyleGAN3)
│
├── network/                      # Wi-Fi P2P File Sharing
│   ├── WifiDirectManager.java    # Wi-Fi Direct peer discovery & connection
│   ├── FileSenderTask.java       # Send encrypted files over socket
│   └── FileReceiverTask.java     # Receive encrypted files over socket
│
├── database/                     # Data Persistence (Room)
│   ├── VaultDatabase.java        # Room database (v2)
│   ├── FileItem.java             # Entity: File metadata (encrypted files)
│   └── FileDao.java              # Data Access Object (CRUD operations)
│
└── utils/                        # Utilities
    ├── FileUtils.java            # File operations & URI conversion
    ├── ZipUtils.java             # Zip/unzip operations
    └── AuditLogger.java          # Audit logging
```

---

## 🔐 1. Project Architecture & Access Control

### Vault Access
- **Real Vault PIN**: `1234` → Opens `VaultActivity`
- **Decoy Vault PIN**: `9999` → Opens `DecoyActivity`
- **Front-end**: Calculator app (deniable access)

### Vault Components
1. **VaultActivity**
   - Manages encrypted file storage
   - Displays file list with metadata (size, date)
   - File upload, decryption, deletion
   - Bottom navigation: Files, Sharing, Settings
   - Selection mode for batch operations

2. **DecoyActivity**
   - Fake vault with dummy files
   - Under duress/coercion, user opens this vault
   - Prevents actual vault disclosure

---

## ✨ 2. Current Features & Modules

### A. **Encryption Module** (`crypto/`)

#### CryptoManager.java
- **Algorithm**: AES-256 GCM (Galois/Counter Mode)
- **Key Size**: 256 bits
- **IV Size**: 96 bits (12 bytes)
- **Authentication Tag**: 128 bits
- **Implementation**:
  ```java
  encrypt(plainText) → Base64(IV + CipherText)
  decrypt(encryptedText) → plainText
  ```
- **Features**:
  - Authenticated encryption (AEAD)
  - Secure random IV generation per encryption
  - Built-in integrity verification

#### SecretSharing.java (Shamir's Secret Sharing)
- **Scheme**: (k, n) threshold scheme (e.g., 2-of-3)
- **Prime Field**: 257
- **Implementation**:
  ```
  splitKey(byte[] key, n=shares, k=threshold)
    → List<String> shares (x-payload format)
  
  combineShares(List<String> shares)
    → byte[] recovered key (Lagrange interpolation)
  ```
- **Use Case**: Distribute encryption key across k friends; any k shares can recover it

---

### B. **Steganography Module** (`ai/`)

#### StegoHelper.java (LSB Steganography)
- **Method**: 2-bit LSB embedding per RGB channel
- **Capacity**: `(width × height × 3) / 4` bytes
- **Embedding Process**:
  1. Prepend 4-byte big-endian length header
  2. Scale carrier image to required size
  3. Embed 2 bits per channel (R, G, B)
  4. Output: Stego image (visually identical to original)

- **Extraction Process**:
  1. Extract 2 bits from each R, G, B channel
  2. Read 4-byte header (data length)
  3. Validate and extract payload

#### TextureSynthesizer.java
- Generates synthetic textures as cover images
- Integration point for TensorFlow Lite

#### TFLiteManager.java (AI Model)
- **Model**: `chameleon_engine.tflite` (StyleGAN3 LHQ-based)
- **Input**: Latent vector (z_dim=512)
- **Output**: Synthetic image (256×256 RGB)
- **Purpose**: Generate realistic carrier images for steganography
- **Implementation**:
  ```java
  runInference(float[] latentVector)
    → float[][][][] (1, 256, 256, 3) image tensor
  ```

---

### C. **File Storage & Database** (`database/`)

#### FileItem (Entity)
```java
@Entity(tableName = "files")
- id (PK, auto-increment)
- fileName (String)
- filePath (String) // Path to encrypted file
- iv (String) // Base64-encoded IV for decryption
- fileSize (long)
- dateAdded (long) // Timestamp
- isDecoy (boolean) // Decoy vault flag
- fileType (String) // MIME type
```

#### VaultDatabase
- Room database (version 2)
- Singleton pattern
- Query allowed on main thread (Note: production should use background threads)

#### FileDao
- CRUD operations on FileItem
- Query, insert, update, delete

---

### D. **Network & Secure Sharing** (`network/`)

#### WifiDirectManager.java
- **Technology**: Wi-Fi Direct (P2P)
- **Permissions Required**:
  - `ACCESS_WIFI_STATE`
  - `CHANGE_WIFI_STATE`
  - `ACCESS_FINE_LOCATION` (for API 31+)
  - `NEARBY_WIFI_DEVICES` (for API 33+)
- **Features**:
  - Peer discovery
  - Group formation (Group Owner negotiation)
  - Connection management
  - Broadcast receiver for Wi-Fi events

#### FileSenderTask.java
- **Protocol**: Custom TCP socket (port 8988)
- **Payload Format**:
  ```
  [UTF fileName][UTF IV][UTF key][File content]
  ```
- **Features**:
  - Send encrypted files with metadata
  - Transfer key and IV alongside encrypted file
  - Async task with callback

#### FileReceiverTask.java
- **Protocol**: ServerSocket listener (port 8988)
- **Features**:
  - Receive encrypted files from peers
  - Extract metadata (fileName, IV, key)
  - Store in local database/storage
  - Save received files with timestamp

---

### E. **UI Layer** (`ui/`)

#### MainActivity.java
- **Front-end**: Calculator interface
- **Hidden Access**: PIN entry embedded in calculator
  - Calculate to "1234" → Real Vault
  - Calculate to "9999" → Decoy Vault
- **UI Components**: GridLayout with buttons (0-9, operators, C, =)

#### VaultActivity.java
- **Layout**: RecyclerView (file list)
- **Features**:
  - File upload (file picker)
  - File decryption & viewing
  - File deletion
  - Cover photo selection for steganography
  - Selection mode (multi-select for batch operations)
  - Bottom navigation (Files, Sharing, Settings)
  - FAB (Add files)

#### TrustRingActivity.java
- **Modes**: Send / Receive
- **Features**:
  - Wi-Fi Direct peer discovery
  - Connect to trusted peers
  - Send encrypted files to peers
  - Receive files from peers
  - Display transfer status

#### FileAdapter.java
- RecyclerView adapter
- Support for selection mode
- File metadata display (name, size, date)
- Thumbnail preview

---

## 🔒 3. Encryption Implementation Details

### Data Flow: Encrypt & Store

```
Plain File
    ↓
[CryptoManager.encrypt(plaintext)]
    ↓
AES-256 GCM
    ├─ Generate random 96-bit IV
    ├─ Encrypt with master key
    └─ Output: Base64(IV + CipherText)
    ↓
Encrypted Bytes (optional: embed in image via steganography)
    ├─ [StegoHelper.embed(data, carrier_image)]
    ├─ LSB: 2 bits per RGB channel
    └─ Output: Stego Image
    ↓
Store Encrypted File + Metadata
    ├─ FileItem: fileName, IV, fileSize, isDecoy
    └─ Room Database
```

### Data Flow: Decrypt & Retrieve

```
FileItem (from database)
    ├─ fileName, filePath, iv
    ↓
[CryptoManager.decrypt(encryptedText)]
    ├─ Extract IV from Base64
    ├─ Decrypt with master key (AES-256 GCM)
    └─ Output: plaintext
    ↓
(Optional) Extract from stego image
    ├─ [StegoHelper.extract(stego_image)]
    ├─ Read 4-byte header (length)
    ├─ Extract 2 bits per RGB channel
    └─ Output: encrypted_bytes
    ↓
Decrypted File (ready for use)
```

### Master Key Management
- Stored in `CryptoManager` instance
- Can be overridden via `recoveredKeyOverride` (for secret sharing recovery)
- Default: randomly generated AES-256 key on first run

---

## 🎨 4. UI Structure & Navigation

### Main Navigation Flow

```
MainActivity (Calculator)
    ├─ PIN: 1234 → VaultActivity (Real Vault)
    └─ PIN: 9999 → DecoyActivity (Fake Vault)

VaultActivity (Real Vault)
    ├─ Bottom Nav: Files (RecyclerView of FileItems)
    │                 ├─ FAB: Add files (file picker)
    │                 ├─ Long-click: Enter selection mode
    │                 ├─ Selected files: Share / Delete
    │                 └─ Cover photo: Select for steganography
    │
    ├─ Bottom Nav: Sharing
    │                 ├─ TrustRingActivity (MODE_SEND)
    │                 ├─ TrustRingActivity (MODE_RECEIVE)
    │                 └─ ReceivedFilesActivity
    │
    └─ Bottom Nav: Settings
                     ├─ SplitKeyFilesActivity (Export key shares)
                     └─ RecoverKeyActivity (Import & recover key)

DecoyActivity (Decoy Vault)
    └─ Same UI as VaultActivity but with dummy data (isDecoy=true)

ShareActivity
    └─ System share dialog (send files to external apps)
```

### RecyclerView (FileAdapter)
- **ViewHolder**: Displays file thumbnail, name, size, date
- **Interactions**:
  - Single-click: View/decrypt file
  - Long-click: Enter multi-select mode
  - Batch delete/share from selection

---

## 💾 5. Media Handling & File Storage

### Storage Locations
- **Internal Storage**: `app/files/` (private to app)
  - Encrypted files stored here
  - Room database: `vault_database`
  - Cache dir: `app/cache/`

### File Operations

#### Upload (Add Files)
1. **File Picker**: User selects file via `ActivityResultLauncher`
2. **Read to Memory**: Read file bytes into `ByteArray`
3. **Encrypt**: `CryptoManager.encrypt()` → Base64(IV + CipherText)
4. **Save Encrypted**: Write encrypted bytes to internal storage
5. **Store Metadata**: Insert `FileItem` into Room database
   - fileName, filePath (encrypted), iv, fileSize, fileType

#### Download/Decrypt
1. **Query Database**: Retrieve `FileItem` by ID
2. **Extract IV**: Decode Base64 IV from database
3. **Read Encrypted File**: Read from internal storage
4. **Decrypt**: `CryptoManager.decrypt()` → plaintext
5. **Display/Share**: Show file or share via Intent

#### Optional Steganography
- **Hide in Image**: `StegoHelper.embed(encrypted_data, carrier_image)`
  - Carrier image: AI-generated via TensorFlow Lite or user-selected
  - Output: Stego image (appears like normal photo)
  - Storage: Save stego image instead of raw encrypted file

### Permissions (AndroidManifest.xml)
```
READ_MEDIA_IMAGES (Android 13+)
READ_MEDIA_VIDEO  (Android 13+)
READ_MEDIA_AUDIO  (Android 13+)
READ_EXTERNAL_STORAGE (Android 12 and below, maxSdk=32)
INTERNET (for Wi-Fi Direct)
CHANGE_WIFI_STATE
ACCESS_WIFI_STATE
ACCESS_FINE_LOCATION
```

### FileProvider Configuration
- **Authority**: `com.example.stegovaultmp.fileprovider`
- **Purpose**: Secure content sharing with other apps
- **Paths**: Defined in `res/xml/file_paths.xml`

---

## 🔄 Network Communication

### Wi-Fi Direct Architecture
```
Device A (Group Owner)           Device B (Client)
[ServerSocket:8988]      ←→      [Socket → GroupOwner:8988]
  ↓                               ↓
[FileReceiverTask]               [FileSenderTask]
  ├─ Listen on port              ├─ Connect to Group Owner
  ├─ Receive encrypted file      ├─ Send encrypted file
  └─ Store in DB                 └─ Transfer key + IV
```

### Protocol
```
[fileName UTF String]
[IV Base64 UTF String]
[Key Base64 UTF String]
[File Content (bytes)]
```

### Security
- Encrypted files transmitted (double layer with network encryption possible)
- IV and key sent along with file
- No authentication layer (assumes trusted network)

---

## 🤖 AI Integration

### Chameleon Engine (StyleGAN3 LHQ)
- **Model File**: `chameleon_engine.tflite`
- **Purpose**: Generate synthetic carrier images for steganography
- **Input**: 512-dim latent vector
- **Output**: 256×256 RGB image
- **Advantage**: Creates realistic, unique carrier images that don't exist in image databases

### TextureSynthesizer
- Wrapper around TFLiteManager
- High-level API for texture generation

### Use Case
```
Generate Synthetic Image
    ↓ (via TFLiteManager)
256×256 Carrier Image (AI-generated, unique)
    ↓ (via StegoHelper)
Embed encrypted data (2-bit LSB)
    ↓
Stego Image (appears like normal photo)
```

---

## 📊 Build Configuration

### Gradle Dependencies
```
androidx.appcompat:1.6.1
com.google.android.material:1.10.0
androidx.activity:1.8.0
androidx.constraintlayout:2.1.4
androidx.room:2.6.1
org.tensorflow:tensorflow-lite:2.16.1
```

### Lint Settings
- `abortOnError = false` (non-critical errors don't fail build)
- Packaging:
  - Picks first `.so` for JNI libs (for TensorFlow Lite)
  - Excludes META-INF files to avoid conflicts

---

## 🔑 Key Features Summary

| Feature | Implementation | Tech Stack |
|---------|-----------------|------------|
| **Encryption** | AES-256 GCM | javax.crypto.Cipher |
| **Steganography** | LSB 2-bit per channel | Custom StegoHelper |
| **AI Cover Images** | StyleGAN3 LHQ | TensorFlow Lite 2.16.1 |
| **Secret Sharing** | Shamir's scheme (k-of-n) | Custom polynomial interpolation |
| **File Storage** | Room Database + internal storage | androidx.room |
| **Secure Sharing** | Wi-Fi Direct P2P | android.net.wifi.p2p |
| **UI Framework** | Material Design + RecyclerView | androidx.material, androidx.recyclerview |
| **Decoy Mode** | Separate decoy vault | Another VaultActivity instance |

---

## 🚀 Workflow Overview

### Typical User Workflow

1. **Open App** → MainActivity (calculator disguise)
2. **Enter PIN**:
   - `1234` → Real VaultActivity
   - `9999` → DecoyActivity
3. **In Real Vault**:
   - **Add File**: FAB → File picker → Encrypt → Store in DB
   - **View File**: Tap file → Decrypt → Display
   - **Share File**: Long-click → Selection mode → Send via TrustRing
   - **Backup Key**: SplitKeyFilesActivity → Generate shares (2-of-3)
4. **Share with Trust Ring**:
   - TrustRingActivity (MODE_SEND) → Discover peers
   - Select peer → FileSenderTask → Send encrypted file + key
5. **Receive File**:
   - TrustRingActivity (MODE_RECEIVE) → Wait for peers
   - FileReceiverTask → Receive encrypted file → Store in DB

---

## 🛡️ Security Considerations

### Implemented
✅ AES-256 GCM encryption
✅ Authenticated encryption (AEAD)
✅ Steganography (visual stealth)
✅ AI-generated cover images (unique, not in databases)
✅ Secret sharing (key distribution)
✅ Decoy vault (duress access)
✅ Secure file sharing (encrypted transfer)

### To Consider
⚠️ Root access bypass (if device is rooted)
⚠️ Memory dump attacks (encryption keys in RAM)
⚠️ Side-channel attacks (timing, power analysis)
⚠️ Wi-Fi Direct group owner authentication (no mutual auth)
⚠️ No end-to-end encryption for peer transfers (could add TLS)

---

## 📝 Version Info
- **App**: StegoVaultMP v1.0
- **Target SDK**: 34
- **Min SDK**: 24
- **Java Version**: 11
- **Build System**: Gradle 9.0.0

---

## 🎯 Next Steps for Development

Potential enhancements:
1. **Biometric authentication** (fingerprint/face unlock)
2. **End-to-end encryption** for peer transfers (TLS)
3. **Cloud sync** with encrypted storage
4. **Batch steganography** (multiple files in one image)
5. **Advanced analytics** on file transfer history
6. **Hardware security module** (Keystore integration)
