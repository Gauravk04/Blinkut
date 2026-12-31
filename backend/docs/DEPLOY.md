# Deploy on one server

The server runs the same Compose stack as a laptop, with Caddy in front for HTTPS. Only ports 80 and
443 are public.

## 1. Create the server

- Ubuntu 24.04, about 4 vCPUs, 8 GB of memory and 40 GB of disk.
- In the provider's firewall, allow inbound 22 (SSH), 80 and 443 only.
- Point a domain (an `A` record) at the server's IP. Without a domain, use `<ip>.sslip.io`, for
  example `203.0.113.10.sslip.io`.

## 2. Install Docker

```sh
ssh <user>@<server-ip>
curl -fsSL https://get.docker.com | sudo sh
sudo apt-get install -y git make
sudo usermod -aG docker $USER

# Keep container logs from filling the disk.
echo '{"log-driver":"json-file","log-opts":{"max-size":"50m","max-file":"3"}}' \
  | sudo tee /etc/docker/daemon.json
sudo systemctl restart docker
exit
```

Log in again so that the group change applies.

## 3. Configure

```sh
git clone https://github.com/Gauravk04/Blinkut.git && cd Blinkut/backend
cp .env.example .env
cp config/application-local.example.yml config/application-local.yml
openssl rand -hex 24    # run once for each password or secret below
nano .env               # DOMAIN, POSTGRES_PASSWORD, GRAFANA_PASSWORD
nano config/application-local.yml
chmod 600 .env
chmod 644 config/application-local.yml   # the containers run as another user and must read it
```

In `config/application-local.yml`:

| Setting | Value on the server |
|---|---|
| `security.jwt-secret` | a new random value, not the one from your laptop |
| `checkout.webhook-secret` | the value given in the assessment brief |
| `eval.enabled` | `true` while the application is being evaluated |
| `ops.gemini.api-key` | your Gemini key |

## 4. Start

```sh
make server-up          # the first run builds the images and takes a while
curl -s -o /dev/null -w '%{http_code}\n' https://<domain>/api/stores/s1/products   # 401: it is up
```

To update later: `git pull && make server-up`. To stop: `make server-down` (data is kept).

## 5. Dashboard and copilot

They are not public. Open them through SSH from your laptop, then use
`http://localhost:3000` (Grafana) and `localhost:8086` (ops copilot):

```sh
ssh -L 3000:localhost:3000 -L 8086:localhost:8086 <user>@<server-ip>
```

## 6. Load test

Run it from your laptop, not from the server, so the test does not compete with what it measures.

```sh
make load URL=https://<domain>
```

This writes `load/report.md`. `RATE`, `STOCK`, `USERS` and `PEAK` can be changed, for example
`make load URL=https://<domain> RATE=1000`. Add the server's size to the report, because the numbers
depend on it. The run fails if more orders are confirmed than there was stock.

## Before the evaluation

Both change what an automated grader sees, so choose them after a load test:

- `blinkut.admission.admissions-per-second` (default 200): buyers above this rate for one product get
  429. A grader that does not retry then sells fewer units than the stock.
- `blinkut.payment-mock.min-delay` / `max-delay` (default 200ms to 2s): if the grader sends its own
  webhooks, the mock's answer can arrive first. A longer delay avoids that.
