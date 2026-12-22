# Noor Deal — Production Deployment Guide (Neon + Render Forever Free Tiers)

This guide walks you through deploying **Noor Deal** to **Render** (Free Web Service) connected to **Neon** (Forever Free Serverless PostgreSQL).

---

## 💡 Free Tier Quirks to Keep in Mind

1. **Render Free Web Service (Spin Down)**:
   - Render's free tier instances **spin down after 15 minutes of inactivity**.
   - When a visitor or your client opens the store after inactivity, the first request will take **30–50 seconds** while Render boots up the Java JVM and starts the server. Subsequent requests will be lightning fast.
2. **Neon Free Tier (Scale to Zero)**:
   - Neon databases on the free tier scale to zero when idle to save resources. The very first database query after inactivity may take **1–2 seconds** to wake up.
3. **Image Storage on Free Tier**:
   - Render's free web services use ephemeral filesystems (the `uploads/` folder will reset if the service redeploys or spins down permanently). For forever-free persistent image storage, consider keeping uploads lightweight or connecting a free image storage API (like Cloudinary or Supabase Storage) in the future.

---

## Step 1: Set Up Neon PostgreSQL Database

1. **Create Project**:
   - Go to [Neon](https://neon.tech) and create a free project.
2. **Get Connection String**:
   - Copy your PostgreSQL connection string:
     `postgresql://[user]:[password]@[host]/[dbname]?sslmode=require`
3. **Initialize Database Tables**:
   - Run `ResellerShema.sql` and `001_products.sql` in the Neon SQL Editor.

---

## Step 2: Deploy to Render Free Tier

1. **Create Web Service**:
   - Go to [Render Dashboard](https://dashboard.render.com), click **New +** -> **Web Service**.
   - Connect your GitHub repository.
2. **Settings**:
   - **Name**: `noor-deal`
   - **Runtime**: `Java`
   - **Build Command**: 
     ```bash
     mvn clean package -DskipTests
     ```
   - **Start Command**: 
     ```bash
     mvn exec:java -Dexec.mainClass="com.saas.core.Application"
     ```
   - **Instance Type**: **Free**

3. **Environment Variables**:
   Add these under **Environment**:
   - `PORT` = `8080`
   - `DB_URL` = `jdbc:postgresql://[YOUR_NEON_HOST]/[DB_NAME]?sslmode=require`
   - `DB_USER` = `[Your Neon DB User]`
   - `DB_PASSWORD` = `[Your Neon DB Password]`

4. Click **Create Web Service**.

---

## Step 3: Verify & Test

1. Once deployed, open your Render URL:
   - **Storefront**: `https://your-app-name.onrender.com/store/noor-deal`
   - **Seller Login**: `https://your-app-name.onrender.com/`
2. Remember that the first load after idle time might take a minute to wake up the free instances!

---

### 🎉 The Finish Line
Your forever-free multi-webstore platform is ready to launch! 🥂🦾

