node('cphy'){
    connectiphy_server="codex.partners.connectiphy.com"
    try{
        stage('init'){
            sh("repo init -u buic-scm:p1/project/otp/manifest -b ${params.RELEASE_ID} -g all --quiet  --repo-branch=stable-conti --repo-url=buic-scm:IIC_SW_Tools/git-repo --no-repo-verify")
        }
        stage('fetch'){
            sh('[ ! -d .repo/remote_manifests/ ] && repo sync || true')
            sh('repo sync --network-only -j1')
        }
        stage('push')
        {
            sh("""
                export http_proxy="http://cntlm:3128"
                export https_proxy="https://cntlm:3128"

                pushd .repo/manifests
                    git remote update
                    git push --force https://antonio.quintero%40continental-corporation.com:Xh%5eojh62@${connectiphy_server}/p1/project/otp/manifest.git refs/remotes/origin/*:refs/heads/*
                    git push --force https://antonio.quintero%40continental-corporation.com:Xh%5eojh62@${connectiphy_server}/p1/project/otp/manifest.git refs/tags/*:refs/tags/*
                popd
                IFS=\$'\n' remote_package=(\$(repo list))
                for line in "\${remote_package[@]}"; do
                    path=\$(echo \${line} | cut -d: -f1 | tr -d '[:space:]')
                    remote=\$(echo \${line} | cut -d: -f2| tr -d '[:space:]')
                    pushd .repo/projects/\${path}.git
                        git push --force https://antonio.quintero%40continental-corporation.com:Xh%5eojh62@${connectiphy_server}/\${remote}.git refs/remotes/origin/*:refs/heads/*
                        git push --force https://antonio.quintero%40continental-corporation.com:Xh%5eojh62@${connectiphy_server}/\${remote}.git refs/tags/*:refs/tags/*
                        # Tempral change to delete tthe propagated srikanth_inc_tag
                        git tag -d srikanth_inc_tag 2>/dev/null || :
                        git push --force https://antonio.quintero%40continental-corporation.com:Xh%5eojh62@${connectiphy_server}/\${remote}.git :refs/tags/srikanth_inc_tag 2>/dev/null :
                    popd
                done"""
            )
        } /* push */
        stage('pull tags'){
            sh("""
                export http_proxy="http://cntlm:3128"
                export https_proxy="https://cntlm:3128"

                IFS=\$'\n' remote_package=(\$(repo list))
                for line in "\${remote_package[@]}"; do
                    path=\$(echo \${line} | cut -d: -f1 | tr -d '[:space:]')
                    remote=\$(echo \${line} | cut -d: -f2| tr -d '[:space:]')
                    pushd .repo/projects/\${path}.git
                        git fetch --tags https://antonio.quintero%40continental-corporation.com:Xh%5eojh62@${connectiphy_server}/\${remote}.git
                        git push origin --tags
                    popd
                done"""
            )
        }
        stage('push toolchain'){
            sh("""
            export http_proxy="http://cntlm:3128"
            export https_proxy="https://cntlm:3128"
            [ -d release-${params.CHIPSET}.git ] || git clone  buic-scm:p1/project/otp-toolchain/release-${params.CHIPSET} --bare
            pushd release-${params.CHIPSET}.git
               git fetch origin +refs/heads/*:refs/heads/* --prune
               git push --mirror https://antonio.quintero%40continental-corporation.com:Xh%5eojh62@${connectiphy_server}/p1/project/otp-toolchain/release-${params.CHIPSET}.git
            popd""")
        } /* push toolchain */
        stage('push host'){
            sh("""
                export http_proxy="http://cntlm:3128"
                export https_proxy="https://cntlm:3128"

                [ -d release-generic.git ] || git clone  buic-scm:p1/project/otp-host/release-generic --bare
                pushd release-generic.git
                    git fetch origin +refs/heads/*:refs/heads/* --prune
                    git push --mirror https://antonio.quintero%40continental-corporation.com:Xh%5eojh62@${connectiphy_server}/p1/project/otp-host/release-generic.git
                popd""")
        } /* push host */
    } finally {
        deleteDir()
    } /* finally */
}
