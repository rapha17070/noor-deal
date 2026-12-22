"""
Optimized Amazon Scraper - Extracts ONLY: title, price, rating, review_count, availability
Uses lightweight requests-based fetcher (no Playwright context issues).
"""
import random
import time
import re
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel
from typing import List, Optional
from scrapling import Fetcher

app = FastAPI(title="Amazon Product Scraper (Optimized)")

class ScrapeRequest(BaseModel):
    urls: List[str]  # Amazon product URLs only

class Product(BaseModel):
    success: bool
    url: str
    title: Optional[str] = None
    price: Optional[str] = None
    currency: Optional[str] = None
    rating: Optional[str] = None
    review_count: Optional[str] = None
    availability: Optional[str] = None
    error: Optional[str] = None

class ScrapeResponse(BaseModel):
    results: List[Product]

# Configure Fetcher globally
Fetcher.configure(adaptive=True)

def scrape_amazon(url: str) -> dict:
    """
    Fast extraction using requests-based fetcher (no Playwright).
    """
    fetcher = Fetcher()
    
    try:
        page = fetcher.get(url)
        
        # Anti-bot detection
        content = page.html_content or ""
        if getattr(page, 'status', 200) == 503 or "captcha" in content.lower():
            return {"success": False, "url": url, "error": "Blocked by anti-bot"}
        
        # Title
        title_el = page.css('#productTitle', adaptive=True).first
        title = title_el.text.strip() if title_el else None
        
        # Price: find in HTML using regex (more reliable than CSS for localized pages)
        price = None
        currency = "USD"
        
        # Try CSS first
        price_el = page.css('#tp_price_block_total_price_ww .a-offscreen, .priceToPay .a-offscreen, #priceblock_ourprice .a-offscreen', adaptive=True).first
        if price_el:
            price = price_el.text.strip()
        
        # Fallback: regex search in HTML for USD prices
        if not price:
            usd_matches = re.findall(r'\$[0-9,]+\.[0-9]{2}', content)
            if usd_matches:
                price = usd_matches[0]
                currency = "$"
        
        # Fallback: combine whole + fraction from CSS
        if not price:
            whole_el = page.css('.a-price-whole', adaptive=True).first
            fraction_el = page.css('.a-price-fraction', adaptive=True).first
            if whole_el:
                whole = whole_el.text.strip().replace(',', '')
                fraction = fraction_el.text.strip() if fraction_el else '00'
                price = f"${whole}.{fraction}"
                currency = "$"
        
        # Detect currency from price
        if price:
            currency_match = re.match(r'^([A-Z]{3}|[$€£¥₹])', price)
            if currency_match:
                currency = currency_match.group(1)
        
        # Rating
        rating_el = page.css('[data-testid=rating], .a-icon-alt', adaptive=True).first
        rating = rating_el.text.strip() if rating_el else None
        
        # Review count
        review_el = page.css('#acrCustomerReviewText, [data-hook=total-review-count]', adaptive=True).first
        review_count = review_el.text.strip() if review_el else None
        
        # Availability
        avail_el = page.css('#availability', adaptive=True).first
        availability = avail_el.text.strip() if avail_el else None
        
        return {
            "success": True,
            "url": url,
            "title": title,
            "price": price,
            "currency": currency,
            "rating": rating,
            "review_count": review_count,
            "availability": availability,
            "error": None
        }
        
    except Exception as e:
        return {"success": False, "url": url, "error": str(e)}

@app.post("/scrape", response_model=ScrapeResponse)
def scrape_batch(req: ScrapeRequest):
    """Scrape multiple Amazon URLs with polite delays."""
    results = []
    for url in req.urls:
        time.sleep(random.uniform(1.5, 3.0))
        result = scrape_amazon(url)
        results.append(Product(**result))
    return ScrapeResponse(results=results)

@app.get("/health")
def health(): return {"status": "ok", "service": "amazon-scraper-optimized"}

if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="0.0.0.0", port=8001)