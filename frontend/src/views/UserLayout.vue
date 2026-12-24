<template>
  <main>
    <!-- Another batch or topic is another page, also after a leap in the history of the browser -->
    <RouterView :key="$route.path" />
  </main>
</template>

<style scoped>
main {
  box-sizing: border-box;
  max-width: 1200px;
  margin: 0 auto;
  padding: 20px 24px 40px;
}
</style>
