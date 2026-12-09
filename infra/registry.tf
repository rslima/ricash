resource "digitalocean_container_registry" "ricash" {
  name                   = "ricash"
  subscription_tier_slug = "basic" # starter caps storage at 500 MB
  region                 = var.do_region
}
