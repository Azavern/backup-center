// Static pages for the Cloudflare tunnel. Only the four files below are public.
package main

import (
	"log"
	"net"
	"net/http"
	"os"
	"strconv"
	"time"
)

func main() {
	files := map[string]string{
		"/index.html":        "text/html; charset=utf-8",
		"/privasi.html":      "text/html; charset=utf-8",
		"/backup-center.svg": "image/svg+xml",
		"/backup-center.css": "text/css; charset=utf-8",
	}
	body := make(map[string][]byte)
	for path := range files {
		data, err := os.ReadFile("public" + path)
		if err != nil {
			log.Fatal(err)
		}
		body[path] = data
	}
	serve := func(w http.ResponseWriter, r *http.Request) {
		h := w.Header()
		h.Set("X-Content-Type-Options", "nosniff")
		h.Set("Referrer-Policy", "no-referrer")
		h.Set("Content-Security-Policy", "default-src 'none'; img-src 'self'; style-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'")
		if r.Method != http.MethodGet && r.Method != http.MethodHead {
			h.Set("Allow", "GET, HEAD")
			http.Error(w, "Metode tidak diizinkan", http.StatusMethodNotAllowed)
			return
		}
		if r.Header.Get("X-Forwarded-Proto") == "http" {
			http.Redirect(w, r, "https://backup.sailox.my.id"+r.URL.EscapedPath(), http.StatusPermanentRedirect)
			return
		}
		path := r.URL.Path
		if path == "/" {
			path = "/index.html"
		}
		data, ok := body[path]
		if !ok {
			http.NotFound(w, r)
			return
		}
		h.Set("Content-Type", files[path])
		h.Set("Content-Length", strconv.Itoa(len(data)))
		// Prevent automatic analytics injection by the edge proxy.
		h.Set("Cache-Control", "public, no-transform, max-age=300")
		if r.Method == http.MethodGet {
			_, _ = w.Write(data)
		}
	}
	listener, err := net.Listen("unix", os.Getenv("RUNTIME_DIRECTORY")+"/site.sock")
	if err != nil {
		log.Fatal(err)
	}
	server := &http.Server{
		Handler:           http.HandlerFunc(serve),
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       10 * time.Second,
		WriteTimeout:      10 * time.Second,
		IdleTimeout:       60 * time.Second,
		MaxHeaderBytes:    32768,
	}
	log.Fatal(server.Serve(listener))
}
