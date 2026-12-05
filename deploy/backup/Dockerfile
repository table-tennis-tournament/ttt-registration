# Small image that dumps the MariaDB database and uploads it with rclone
FROM alpine:3.24

RUN apk add --no-cache bash curl mariadb-client rclone tzdata

COPY backup.sh scheduler.sh /usr/local/bin/
RUN chmod +x /usr/local/bin/backup.sh /usr/local/bin/scheduler.sh

ENV RCLONE_CONFIG=/config/rclone/rclone.conf

CMD ["scheduler.sh"]
