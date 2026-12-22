#!/usr/bin/env python3
"""
Amazon Scraper CLI - Called directly from Java via ProcessBuilder
Usage: python scrape_cli.py "https://www.amazon.com/dp/ASIN1" "https://www.amazon.com/dp/ASIN2"
Output: Clean JSON to stdout
"""
import json
import sys
import os
import time
import openpyxl
# Add scraper path
sys.path.insert(0, os.path.join(os.path.dirname(__file__), 'scraper_service'))

from main_fixed import scrape_amazon

def main():
    if len(sys.argv) < 2:
        print(json.dumps({"error": "Usage: python scrape_cli.py <url1> [url2] ..."}), file=sys.stderr)
        sys.exit(1)
    
    urls = sys.argv[1:]
    results = []
    
    for i, url in enumerate(urls):
        if i > 0:
            time.sleep(1.5)  # Polite delay between requests
        
        try:
            result = scrape_amazon(url)
            results.append(result)
        except Exception as e:
            results.append({
                "success": False,
                "url": url,
                "error": str(e)
            })
    
    # Output clean JSON to stdout
    output = {"results": results}
    print(json.dumps(output, ensure_ascii=False))

if __name__ == "__main__":
    main()