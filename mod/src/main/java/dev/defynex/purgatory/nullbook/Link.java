package dev.defynex.purgatory.nullbook;

public record Link(PortalEnd a, PortalEnd b, String owner, long expires) {
   public Link(PortalEnd a, PortalEnd b) {
      this(a, b, null, 0L);
   }

   public PortalEnd other(PortalEnd end) {
      return end.equals(this.a) ? this.b : this.a;
   }

   public boolean oneWay() {
      return this.owner != null;
   }
}
