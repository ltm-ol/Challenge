# Challenge

This application is built based on JDK 24, and not using any external library.
There are 3 version (3 main function in 3 files):
* Fast version: Fastest, pull all file content to ram, multithread
* Easy coding version: Most readable code, multithread, use ram less efficient than 2 others
* Save resource version: One thread, use the least resource 

# Testing

## Test computer:
* CPU: Ryzen 5 7600
* RAM: 32GB DDR5
* SSD: NVME PCIE_4.0 x4   
* OS: Linux

Process time is less when Linux cached file to RAM

### Fast version:

```
java
-classpath
/home/work/IdeaProjects/Challenge/target/classes
com.challenge.FastVersion
--input
ad_data.csv
--output
output
```

* Process time: ~ 500ms - 1000ms
* Peak memory use: ~ 1GB

### Save resources version:

```
java
-classpath
/home/work/IdeaProjects/Challenge/target/classes
com.challenge.SaveResourceVersion
--input
ad_data.csv
--output
output
```

* Process time: ~ 1950ms - 2150ms
* Peak memory use: ~ less than 50MB

## Easy coding version:

```
java
-classpath
/home/work/IdeaProjects/Challenge/target/classes
com.challenge.EasyCodeVersion
--input
ad_data.csv
--output
output
```

* Process time: ~ 1600ms - 1800ms
* Peak memory use: ~ 1.3GB






