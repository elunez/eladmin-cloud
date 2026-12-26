<template>
  <div style="padding: 8px 20px 16px;">
    <S3 ref="s3" />
  </div>
</template>

<script>
import S3 from './s3/index'

export default {
  name: 'Storage',
  components: { S3 }
}
</script>
