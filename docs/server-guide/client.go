// Standard library only. Run: go run client.go list|model|chat|stream
package main

import (
	"bufio"
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"strings"
	"time"
)

type Msg struct {
	Role    string `json:"role"`
	Content string `json:"content"`
}
type Reply struct {
	Error   *struct{ Message string }
	Choices []struct{ Delta, Message Msg }
	Data    []struct{ ID string }
}

func events(body io.Reader) error {
	lines := bufio.NewScanner(body)
	lines.Buffer(make([]byte, 4096), 4<<20)
	var parts []string
	for lines.Scan() { // ScanLines rebuilds complete lines and removes CRLF.
		line := lines.Text()
		if strings.HasPrefix(line, "data:") {
			parts = append(parts, strings.TrimPrefix(line[5:], " "))
		} else if line == "" && len(parts) != 0 {
			event := strings.Join(parts, "\n")
			parts = nil
			if event == "[DONE]" {
				fmt.Println()
				return nil
			}
			var r Reply
			if err := json.Unmarshal([]byte(event), &r); err != nil {
				return err
			}
			if r.Error != nil {
				return errors.New(r.Error.Message)
			}
			if len(r.Choices) != 0 {
				fmt.Print(r.Choices[0].Delta.Content)
			}
		}
	}
	if err := lines.Err(); err != nil {
		return err
	}
	return errors.New("stream closed before [DONE]")
}

func run(action string) error {
	base := strings.TrimRight(os.Getenv("TINYMODELS_BASE_URL"), "/")
	key, model := os.Getenv("TINYMODELS_API_KEY"), os.Getenv("TINYMODELS_MODEL")
	if base == "" || key == "" || (action != "list" && model == "") {
		return errors.New("set the required environment variables")
	}
	method, path := "GET", "/models"
	var body io.Reader
	switch action {
	case "list":
	case "model":
		path += "/" + url.PathEscape(model)
	case "chat", "stream":
		method, path = "POST", "/chat/completions"
		payload, err := json.Marshal(map[string]any{"model": model, "stream": action == "stream", "messages": []Msg{
			{"user", "Name a planet."}, {"assistant", "Mars."}, {"user", "Give one fact about it."}}})
		if err != nil {
			return err
		}
		body = bytes.NewReader(payload)
	default:
		return errors.New("use list, model, chat or stream")
	}
	req, err := http.NewRequest(method, base+path, body)
	if err != nil {
		return err
	}
	req.Header.Set("Authorization", "Bearer "+key)
	if body != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	client := &http.Client{Timeout: 5 * time.Minute, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
	res, err := client.Do(req)
	if err != nil {
		return err
	}
	defer res.Body.Close()
	if res.StatusCode < 200 || res.StatusCode >= 300 {
		return fmt.Errorf("HTTP %d", res.StatusCode)
	}
	if action == "stream" {
		return events(res.Body)
	}
	if action == "model" {
		var record map[string]any
		if err = json.NewDecoder(res.Body).Decode(&record); err != nil {
			return err
		}
		return json.NewEncoder(os.Stdout).Encode(record)
	}
	var r Reply
	if err = json.NewDecoder(res.Body).Decode(&r); err != nil {
		return err
	}
	if action == "list" {
		for _, m := range r.Data {
			fmt.Println(m.ID)
		}
	} else if len(r.Choices) > 0 {
		fmt.Println(r.Choices[0].Message.Content)
	}
	return nil
}
func main() {
	action := "list"
	if len(os.Args) > 1 {
		action = os.Args[1]
	}
	if err := run(action); err != nil {
		fmt.Fprintln(os.Stderr, err)
		os.Exit(1)
	}
}
