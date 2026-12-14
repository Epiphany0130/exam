<template>
  <svg viewBox="0 0 220 202" fill="none" aria-hidden="true">
    <defs>
      <linearGradient id="cover" x1="0" y1="0" x2="1" y2="1">
        <stop stop-color="#7be5bf" />
        <stop offset="1" stop-color="#0aab82" />
      </linearGradient>
      <linearGradient id="spine">
        <stop stop-color="#0da783" />
        <stop offset=".7" stop-color="#007863" />
        <stop offset="1" stop-color="#005949" />
      </linearGradient>
      <linearGradient id="pages" x1="0" y1="0" x2="1" y2="1">
        <stop stop-color="#afd5c9" />
        <stop offset=".3" stop-color="#fff" />
        <stop offset="1" stop-color="#f8fffb" />
      </linearGradient>
      <linearGradient id="sunny">
        <stop stop-color="#ffb03a" />
        <stop offset="1" stop-color="#ffd788" />
      </linearGradient>
      <filter id="soft"><feGaussianBlur stdDeviation="6" /></filter>
    </defs>
    <ellipse
      cx="116"
      cy="165"
      rx="83"
      ry="18"
      fill="#117e61"
      opacity=".19"
      filter="url(#soft)"
    />
    <g transform="rotate(-6 105 120)">
      <path
        d="M26 122L111 94L197 124V141L113 176L27 145Q16 140 26 122"
        fill="url(#spine)"
      />
      <path
        d="M113 155L195 124Q189 131 196 138L113 171Q108 165 113 155"
        fill="url(#pages)"
      />
      <path
        d="M25 121L108 91L196 120Q201 122 196 125L113 158L25 127Q20 124 25 121"
        fill="#159379"
      />
      <path d="M36 134V144M41 136V146" stroke="#77d4b3" stroke-width="2.4" />
    </g>
    <g transform="rotate(7 120 110)">
      <path
        d="M41 99L133 72L194 105V122L113 151L39 120Q30 115 41 99"
        fill="#e79529"
      />
      <path d="M111 136L193 106Q188 112 193 119L112 148Z" fill="#fff9e8" />
      <path
        d="M38 98L126 70L194 102Q200 105 193 108L113 138L37 106Q34 102 38 98"
        fill="url(#sunny)"
      />
    </g>
    <path
      d="M29 78L116 52L187 78V102L110 137L28 104Q16 100 21 85Q23 80 29 78"
      fill="url(#spine)"
    />
    <path
      d="M109 114L186 79Q179 87 186 99L109 133Q101 126 109 114"
      fill="url(#pages)"
    />
    <path
      d="M109 124L173 96M121 123L180 97"
      stroke="#bee3d7"
      stroke-width=".9"
    />
    <path d="M133 113L148 106V131L141 128L133 137Z" fill="#ff8051" />
    <path
      d="M26 80L100 49Q105 47 112 49L186 76Q193 78 187 81L109 117L26 85Q20 83 26 80"
      fill="url(#cover)"
    />
    <path d="M36 85L114 52" stroke="#b1f2d8" stroke-width="2" opacity=".8" />
    <path d="M56 78L93 62L135 77L99 94Z" fill="#ebfff6" />
    <path
      d="M76 78L95 70M88 81L103 75"
      stroke="#66cda9"
      stroke-width="3"
      stroke-linecap="round"
    />
    <path
      d="M38 94V104M44 96V106M90 114V124"
      stroke="#7ae1be"
      stroke-width="3"
    />
    <g transform="translate(171 17) rotate(36)">
      <rect width="16" height="85" rx="5" fill="url(#sunny)" />
      <path d="M0 8C0 -2 16 -2 16 8V13H0" fill="#ff8364" />
      <path d="M0 15h16" stroke="white" stroke-width="5" />
      <path d="M11 18v63" stroke="#efa233" stroke-width="4" />
      <path d="M0 82L8 101L16 82" fill="#ffdfae" />
      <path d="M5 94L8 101L11 94" fill="#204f42" />
    </g>
    <path
      d="M55 27Q55 44 72 44Q55 44 55 61Q54 44 38 44Q54 44 55 27"
      fill="#ffb745"
    />
    <path
      d="M203 60Q203 71 214 71Q203 71 203 82Q202 71 192 71Q202 71 203 60M69 11Q69 18 76 18Q69 18 69 25Q69 18 62 18Q69 18 69 11"
      fill="#47ba94"
    />
    <circle cx="16" cy="58" r="3" fill="white" />
  </svg>
</template>
