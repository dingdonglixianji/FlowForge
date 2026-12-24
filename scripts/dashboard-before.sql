with recursive days(d) as (
                  select date(utc_timestamp()+interval 8 hour)-interval 6 day
                  union all select d+interval 1 day from days where d<date(utc_timestamp()+interval 8 hour)
                )
                select date_format(d,'%Y-%m-%d') as dayLabel,
                  sum(if(delta>0,delta,0)) inbound,sum(if(delta<0,-delta,0)) outbound
                from days left join stock_movements on tenant_id=?
                  and created_at>=d-interval 8 hour and created_at<d+interval 16 hour
                group by d order by d
